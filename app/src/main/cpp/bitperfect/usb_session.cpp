/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Adapted from Mornye (https://github.com/mornyeapp/Mornye),
 * rust_backend/crates/mobile/src/usb_audio/transport.rs,
 * Copyright 2026 zarzet.
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 */

#include "usb_transport_internal.h"

#include <sys/time.h>

#include <algorithm>
#include <cstring>
#include <utility>

using namespace lilybloom::usb_transport;
using namespace usbaudio;

Session::Session(int fd, const std::vector<Candidate> &candidates) {
    libusb_init_option option{};
    option.option = LIBUSB_OPTION_NO_DEVICE_DISCOVERY;
    check(libusb_init_context(&context, &option, 1));
    check(libusb_wrap_sys_device(context, static_cast<intptr_t>(fd), &handle));
    highSpeed = libusb_get_device_speed(libusb_get_device(handle)) >= LIBUSB_SPEED_HIGH;
    check(libusb_set_auto_detach_kernel_driver(handle, 1));
    std::string failure = "No supported USB endpoint";
    for (size_t i = 0; i < candidates.size(); ++i) {
        try {
            configure(candidates[i]);
        } catch (const std::exception &e) {
            failure = e.what();
            release();
            continue;
        }
        chosenIndex = static_cast<int>(i);
        const int packets = packetsPerTransfer();
        for (int s = 0; s < 4; ++s) slots.push_back(std::make_unique<Slot>(packets, chosen.data.maxPacket));
        if (chosen.hasFeedback) feedbackSlot = std::make_unique<Slot>(1, chosen.feedback.maxPacket);
        return;
    }
    throw std::runtime_error(failure);
}

Session::~Session() {
    drain();
    slots.clear();
    feedbackSlot.reset();
    release();
    if (handle) libusb_close(handle);
    if (context) libusb_exit(context);
}

int Session::packetsPerTransfer() const {
    return static_cast<int>(std::min<uint32_t>(std::max<uint32_t>(4000 / interval, 1), 32));
}

void Session::control(bool input, uint8_t request, uint16_t value, uint16_t index, uint8_t *data, uint16_t size,
             bool endpoint) {
    const uint8_t kind = (input ? 0x80 : 0) | 0x20 | (endpoint ? 2 : 1);
    const int n = libusb_control_transfer(handle, kind, request, value, index, data, size, 500);
    check(n);
    require(n == size, "Short USB control response");
}

void Session::configure(const Candidate &c) {
    const auto &ep = c.data;
    require(ep.interval >= 1 && ep.interval <= 4 && ep.maxPacket > 0 && ep.maxPacket <= 3072,
            "Unsupported USB interval/packet size");
    const uint32_t period = (highSpeed ? 125u : 1000u) * (1u << (ep.interval - 1));
    const uint64_t maximumFrames = (static_cast<uint64_t>(c.format.sampleRate) * period + 999999) / 1000000;
    require(maximumFrames * c.format.channels * c.format.subslot <= ep.maxPacket,
            "USB endpoint bandwidth too small");
    for (int interface : {c.control, c.interface}) {
        if (std::find(claimed.begin(), claimed.end(), interface) != claimed.end()) continue;
        check(libusb_claim_interface(handle, interface));
        claimed.push_back(interface);
    }
    chosen = c;
    check(libusb_set_interface_alt_setting(handle, c.interface, 0));
    if (c.uac2) {
        const uint16_t index = static_cast<uint16_t>((c.clock << 8) | c.control);
        uint8_t rate[4];
        std::memcpy(rate, &c.format.sampleRate, 4);
        uint8_t current[4] = {};
        control(true, 1, 0x100, index, current, 4, false);
        if (std::memcmp(current, rate, 4) != 0) control(false, 1, 0x100, index, rate, 4, false);
        control(true, 1, 0x100, index, current, 4, false);
        require(std::memcmp(current, rate, 4) == 0, "USB clock rate could not be verified");
    }
    check(libusb_set_interface_alt_setting(handle, c.interface, c.alternate));
    if (!c.uac2 && ep.rateControl) {
        uint8_t rate[3] = {static_cast<uint8_t>(c.format.sampleRate), static_cast<uint8_t>(c.format.sampleRate >> 8),
                           static_cast<uint8_t>(c.format.sampleRate >> 16)};
        uint8_t current[3] = {};
        control(false, 1, 0x100, ep.address, rate, 3, true);
        control(true, 0x81, 0x100, ep.address, current, 3, true);
        require(std::memcmp(current, rate, 3) == 0, "USB clock rate could not be verified");
    }
    interval = period;
}

void Session::events() {
    timeval timeout{0, 1000};
    check(libusb_handle_events_timeout(context, &timeout));
}

void Session::drain() {
    auto any = [this] {
        for (auto &slot : slots) if (slot->pending) return true;
        return feedbackSlot && feedbackSlot->pending;
    };
    for (auto &slot : slots) if (slot->pending) libusb_cancel_transfer(slot->transfer);
    if (feedbackSlot && feedbackSlot->pending) libusb_cancel_transfer(feedbackSlot->transfer);
    while (any()) {
        timeval timeout{0, 1000};
        libusb_handle_events_timeout(context, &timeout);
    }
}

void Session::release() {
    if (!handle) return;
    if (chosen.alternate > 0) libusb_set_interface_alt_setting(handle, chosen.interface, 0);
    for (auto it = claimed.rbegin(); it != claimed.rend(); ++it) libusb_release_interface(handle, *it);
    claimed.clear();
    chosen = Candidate{};
}

void Session::serve(ControlRequest &request) {
    if (std::chrono::steady_clock::now() > request.deadline) {
        request.reply.set_exception(std::make_exception_ptr(std::runtime_error("USB control request expired")));
        return;
    }
    try {
        control(request.input, request.request, request.value, request.index, request.data.data(),
                static_cast<uint16_t>(request.data.size()), false);
        request.reply.set_value(std::move(request.data));
    } catch (...) {
        request.reply.set_exception(std::current_exception());
    }
}

void Session::run(State &state) {
    const size_t frame = static_cast<size_t>(chosen.format.subslot) * chosen.format.channels;
    const int packets = packetsPerTransfer();
    PacketClock clock(chosen.format.sampleRate, interval);
    uint8_t marker = 0x05;
    auto lastFeedback = std::chrono::steady_clock::now();
    bool started = false;
    for (;;) {
        events();
        std::unique_lock<std::mutex> lock(state.mutex);
        if (state.closed) break;
        if (!state.controls.empty()) {
            auto request = std::move(state.controls.front());
            state.controls.pop_front();
            lock.unlock();
            serve(*request);
            lock.lock();
        }
        if (state.flush != state.flushed) {
            lock.unlock();
            drain();
            lock.lock();
            state.bytes.clear();
            state.frames = 0;
            state.flushed = state.flush;
            for (auto &slot : slots) {
                slot->musicFrames = 0;
                slot->submitted = false;
            }
            clock = PacketClock(chosen.format.sampleRate, interval);
            marker = 0x05;
            started = false;
            state.changed.notify_all();
        }
        for (auto &slot : slots) {
            if (slot->pending || !slot->submitted) continue;
            require(slot->success(), "USB audio transfer failed");
            slot->padShortPackets();
            state.frames += slot->acceptedMusicFrames(frame);
            slot->musicFrames = 0;
            slot->submitted = false;
        }
        if (!state.playing) {
            started = false;
            state.changed.wait_for(lock, std::chrono::milliseconds(20));
            continue;
        }
        if (!started) {
            lastFeedback = std::chrono::steady_clock::now();
            started = true;
        }
        if (feedbackSlot) {
            if (!feedbackSlot->pending) {
                const size_t got = std::min(feedbackSlot->actual(), feedbackSlot->bytes.size());
                if (feedbackSlot->submitted && got > 0 && feedbackSlot->success() &&
                    clock.feedback(feedbackSlot->bytes.data(), got, highSpeed, interval)) {
                    lastFeedback = std::chrono::steady_clock::now();
                }
                const size_t length = chosen.feedback.maxPacket;
                feedbackSlot->submit(handle, chosen.feedback.address, &length, 1);
            }
            require(std::chrono::steady_clock::now() - lastFeedback < std::chrono::seconds(2),
                    "USB feedback stopped or invalid");
        }
        for (auto &slot : slots) {
            if (slot->pending || slot->submitted) continue;
            size_t lengths[32];
            size_t total = 0;
            for (int i = 0; i < packets; ++i) {
                lengths[i] = clock.next() * frame;
                require(lengths[i] <= chosen.data.maxPacket, "USB feedback exceeded endpoint capacity");
                total += lengths[i];
            }
            const size_t available = std::min(total, state.bytes.size()) / frame * frame;
            std::copy(state.bytes.begin(), state.bytes.begin() + static_cast<long>(available), slot->bytes.begin());
            state.bytes.erase(state.bytes.begin(), state.bytes.begin() + static_cast<long>(available));
            finishTransfer(slot->bytes.data(), total, available, chosen.format, marker);
            slot->musicFrames = available / frame;
            slot->submit(handle, chosen.data.address, lengths, packets);
        }
        state.changed.notify_all();
    }
    drain();
}
