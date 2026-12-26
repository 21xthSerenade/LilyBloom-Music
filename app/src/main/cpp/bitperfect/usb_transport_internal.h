/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Adapted from Mornye (https://github.com/mornyeapp/Mornye),
 * rust_backend/crates/mobile/src/usb_audio/transport.rs,
 * Copyright 2026 zarzet.
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 */
#pragma once

// Shared internals of the direct USB transport: usb_session.cpp owns the
// libusb session and transfer loop, usb_transport.cpp owns the output
// queue and the JNI surface. Nothing here is used outside those two files.

#include <libusb.h>

#include "iso_packet_policy.h"
#include "usb_stream.h"

#include <chrono>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <deque>
#include <future>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>

namespace lilybloom::usb_transport {

using lilybloom::usb::IsoPacketView;
using lilybloom::usb::packetCompleted;
using lilybloom::usb::packetMusicBytes;
using lilybloom::usb::packetShort;
using lilybloom::usb::packetUnsentLength;
using lilybloom::usb::packetUnsentOffset;
using usbaudio::Encoding;
using usbaudio::Format;

inline void require(bool condition, const char *message) {
    if (!condition) throw std::runtime_error(message);
}

inline void check(int code) {
    if (code < 0) throw std::runtime_error(std::string("USB error ") + libusb_error_name(code));
}

struct Endpoint {
    uint8_t address = 0;
    uint8_t attributes = 0;
    size_t maxPacket = 0;
    int interval = 0;
    bool rateControl = false;
};

struct Candidate {
    int control = 0;
    int interface = 0;
    int alternate = 0;
    bool uac2 = false;
    int clock = 0;
    Endpoint data;
    bool hasFeedback = false;
    Endpoint feedback;
    Format format;
};

constexpr int kCandidateInts = 17;

struct ControlRequest {
    bool input;
    uint8_t request;
    uint16_t value;
    uint16_t index;
    std::vector<uint8_t> data;
    std::chrono::steady_clock::time_point deadline;
    std::promise<std::vector<uint8_t>> reply;
};

struct State {
    std::mutex mutex;
    std::condition_variable changed;
    std::deque<uint8_t> bytes;
    bool playing = false;
    bool closed = false;
    uint64_t frames = 0;
    uint64_t flush = 0;
    uint64_t flushed = 0;
    std::string error;
    std::deque<std::unique_ptr<ControlRequest>> controls;
};

struct Slot {
    libusb_transfer *transfer = nullptr;
    std::vector<uint8_t> bytes;
    bool pending = false;
    bool submitted = false;
    uint64_t musicFrames = 0;

    Slot(int packets, size_t maxBytes) : bytes(static_cast<size_t>(packets) * maxBytes) {
        transfer = libusb_alloc_transfer(packets);
        require(transfer != nullptr, "USB transfer allocation failed");
    }
    ~Slot() {
        if (transfer) libusb_free_transfer(transfer);
    }

    static void LIBUSB_CALL completed(libusb_transfer *transfer) {
        static_cast<Slot *>(transfer->user_data)->pending = false;
    }

    void submit(libusb_device_handle *handle, uint8_t address, const size_t *lengths, int count) {
        size_t total = 0;
        for (int i = 0; i < count; ++i) total += lengths[i];
        libusb_fill_iso_transfer(transfer, handle, address, bytes.data(), static_cast<int>(total), count,
                                 completed, this, 500);
        for (int i = 0; i < count; ++i) transfer->iso_packet_desc[i].length = static_cast<unsigned>(lengths[i]);
        check(libusb_submit_transfer(transfer));
        pending = true;
        submitted = true;
    }

    bool success() const {
        if (transfer->status != LIBUSB_TRANSFER_COMPLETED) return false;
        const bool outbound = (transfer->endpoint & 0x80) == 0;
        for (int i = 0; i < transfer->num_iso_packets; ++i) {
            const auto &packet = transfer->iso_packet_desc[i];
            if (!packetCompleted({
                    packet.status == LIBUSB_TRANSFER_COMPLETED,
                    outbound,
                    packet.length,
                    packet.actual_length,
                })) {
                return false;
            }
        }
        return true;
    }

    void padShortPackets() {
        const bool outbound = (transfer->endpoint & 0x80) == 0;
        std::size_t start = 0;
        for (int i = 0; i < transfer->num_iso_packets; ++i) {
            const auto &packet = transfer->iso_packet_desc[i];
            const IsoPacketView view{
                packet.status == LIBUSB_TRANSFER_COMPLETED,
                outbound,
                packet.length,
                packet.actual_length,
            };
            if (packetShort(view)) {
                const std::size_t from = packetUnsentOffset(view, start);
                const std::size_t count = packetUnsentLength(view);
                if (from + count <= bytes.size()) {
                    std::fill(bytes.begin() + static_cast<long>(from),
                              bytes.begin() + static_cast<long>(from + count), 0);
                }
            }
            start += packet.length;
        }
    }

    std::size_t acceptedMusicFrames(std::size_t frameBytes) const {
        if (frameBytes == 0) return 0;
        const std::size_t musicBytes = static_cast<std::size_t>(musicFrames) * frameBytes;
        std::size_t start = 0;
        std::size_t accepted = 0;
        for (int i = 0; i < transfer->num_iso_packets; ++i) {
            const auto &packet = transfer->iso_packet_desc[i];
            accepted += packetMusicBytes(
                {packet.status == LIBUSB_TRANSFER_COMPLETED, true, packet.length, packet.actual_length},
                start, musicBytes);
            start += packet.length;
        }
        return accepted / frameBytes;
    }

    size_t actual() const { return transfer->iso_packet_desc[0].actual_length; }
};


class Session {
public:
    libusb_context *context = nullptr;
    libusb_device_handle *handle = nullptr;
    std::vector<int> claimed;
    Candidate chosen;
    int chosenIndex = -1;
    bool highSpeed = false;
    uint32_t interval = 0;
    std::vector<std::unique_ptr<Slot>> slots;
    std::unique_ptr<Slot> feedbackSlot;

    Session(int fd, const std::vector<Candidate> &candidates);
    ~Session();

    int packetsPerTransfer() const;
    void control(bool input, uint8_t request, uint16_t value, uint16_t index, uint8_t *data, uint16_t size,
                 bool endpoint);
    void configure(const Candidate &c);
    void events();
    void drain();
    void release();
    void serve(ControlRequest &request);
    void run(State &state);
};

}  // namespace lilybloom::usb_transport
