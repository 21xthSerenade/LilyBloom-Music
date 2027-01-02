/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Adapted from Mornye (https://github.com/mornyeapp/Mornye),
 * rust_backend/crates/mobile/src/usb_audio/transport.rs,
 * Copyright 2026 zarzet.
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 */

#include <jni.h>
#include <libusb.h>
#include <sys/resource.h>
#include <sys/time.h>

#include "iso_packet_policy.h"

#include <algorithm>
#include <chrono>
#include <condition_variable>
#include <cstring>
#include <deque>
#include <future>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#include "usb_stream.h"

using namespace usbaudio;

#include "usb_transport_internal.h"

using namespace lilybloom::usb_transport;

namespace {
class Output {
    State state;
    std::thread worker;
    size_t frameBytes = 0;
    size_t capacity = 0;

    void throwIfFailed() {
        require(!state.closed, "USB output closed");
        if (!state.error.empty()) throw std::runtime_error(state.error);
    }

public:
    Format format;
    int chosen = -1;

    Output(int fd, std::vector<Candidate> candidates) {
        require(fd >= 0 && !candidates.empty() && candidates.size() <= 32, "Invalid USB device/configuration");
        std::promise<std::pair<int, Format>> opened;
        auto result = opened.get_future();
        worker = std::thread([this, fd, candidates = std::move(candidates), opened = std::move(opened)]() mutable {
            setpriority(PRIO_PROCESS, 0, -16);
            std::unique_ptr<Session> session;
            try {
                session = std::make_unique<Session>(fd, candidates);
                opened.set_value({session->chosenIndex, session->chosen.format});
            } catch (...) {
                opened.set_exception(std::current_exception());
                return;
            }
            try {
                session->run(state);
            } catch (const std::exception &e) {
                std::lock_guard<std::mutex> lock(state.mutex);
                state.error = e.what();
                state.playing = false;
            }
            session.reset();
            std::lock_guard<std::mutex> lock(state.mutex);
            for (auto &request : state.controls) {
                request->reply.set_exception(std::make_exception_ptr(std::runtime_error("USB output closed")));
            }
            state.controls.clear();
            state.changed.notify_all();
        });
        try {
            auto [index, chosenFormat] = result.get();
            chosen = index;
            format = chosenFormat;
        } catch (...) {
            worker.join();
            throw;
        }
        frameBytes = static_cast<size_t>(format.subslot) * format.channels;
        capacity = std::max<size_t>(static_cast<size_t>(format.sampleRate) * frameBytes / 5, 256 * 1024);
    }

    ~Output() { close(); }

    int write(const uint8_t *data, size_t size) {
        require(size <= 256 * 1024 && size % frameBytes == 0, "Invalid USB frame buffer");
        std::lock_guard<std::mutex> lock(state.mutex);
        throwIfFailed();
        const size_t n = std::min(size, capacity - std::min(capacity, state.bytes.size())) / frameBytes * frameBytes;
        state.bytes.insert(state.bytes.end(), data, data + n);
        state.changed.notify_all();
        return static_cast<int>(n);
    }

    size_t capacityFrames() const { return capacity / frameBytes; }

    void setPlaying(bool playing) {
        std::lock_guard<std::mutex> lock(state.mutex);
        throwIfFailed();
        state.playing = playing;
        state.changed.notify_all();
    }

    void flush() {
        std::unique_lock<std::mutex> lock(state.mutex);
        state.playing = false;
        state.flush++;
        state.changed.notify_all();
        const bool done = state.changed.wait_for(lock, std::chrono::seconds(2), [this] {
            return state.flushed == state.flush || !state.error.empty() || state.closed;
        });
        throwIfFailed();
        require(done, "USB cancellation timed out");
    }

    uint64_t frames() {
        std::lock_guard<std::mutex> lock(state.mutex);
        if (!state.error.empty()) throw std::runtime_error(state.error);
        return state.frames;
    }

    std::vector<uint8_t> control(bool input, int request, int value, int index, std::vector<uint8_t> data) {
        auto pending = std::make_unique<ControlRequest>();
        pending->input = input;
        pending->request = static_cast<uint8_t>(request);
        pending->value = static_cast<uint16_t>(value);
        pending->index = static_cast<uint16_t>(index);
        pending->data = std::move(data);
        pending->deadline = std::chrono::steady_clock::now() + std::chrono::seconds(2);
        auto reply = pending->reply.get_future();
        {
            std::lock_guard<std::mutex> lock(state.mutex);
            throwIfFailed();
            require(state.controls.size() < 8, "USB control requests busy");
            state.controls.push_back(std::move(pending));
            state.changed.notify_all();
        }
        require(reply.wait_for(std::chrono::seconds(4)) == std::future_status::ready, "USB control request timed out");
        return reply.get();
    }

    void close() {
        {
            std::lock_guard<std::mutex> lock(state.mutex);
            state.closed = true;
            state.changed.notify_all();
        }
        if (worker.joinable()) worker.join();
    }
};

void report(JNIEnv *env, const std::exception &error) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
}

std::mutex handlesMutex;
std::unordered_map<jlong, std::shared_ptr<Output>> handles;
jlong nextHandle = 1;

std::shared_ptr<Output> get(jlong id) {
    std::lock_guard<std::mutex> lock(handlesMutex);
    auto it = handles.find(id);
    require(it != handles.end(), "USB output handle closed");
    return it->second;
}

std::vector<Candidate> decode(const jint *v, jsize length) {
    require(length > 0 && length % kCandidateInts == 0, "Invalid USB candidate list");
    std::vector<Candidate> result;
    for (jsize at = 0; at < length; at += kCandidateInts) {
        const jint *c = v + at;
        Candidate candidate;
        candidate.control = c[0];
        candidate.interface = c[1];
        candidate.alternate = c[2];
        candidate.uac2 = c[3] != 0;
        candidate.clock = c[4];
        candidate.data.address = static_cast<uint8_t>(c[5]);
        candidate.data.attributes = static_cast<uint8_t>(c[6]);
        candidate.data.maxPacket = static_cast<size_t>(c[7]);
        candidate.data.interval = c[8];
        candidate.data.rateControl = c[9] != 0;
        candidate.hasFeedback = c[10] >= 0;
        candidate.feedback.address = static_cast<uint8_t>(c[10]);
        candidate.feedback.maxPacket = static_cast<size_t>(c[11]);
        candidate.format.sampleRate = static_cast<uint32_t>(c[12]);
        candidate.format.channels = c[13];
        candidate.format.subslot = c[14];
        candidate.format.bits = c[15];
        require(c[16] >= 0 && c[16] <= 3, "Invalid USB encoding");
        candidate.format.encoding = static_cast<Encoding>(c[16]);
        require(candidate.format.channels >= 1 && candidate.format.channels <= 2 && candidate.format.subslot >= 2 &&
                    candidate.format.subslot <= 4 && candidate.format.sampleRate > 0,
                "Invalid USB format");
        result.push_back(candidate);
    }
    return result;
}
}

#define JNI_USB(name) Java_com_lilybloom_music_playback_audio_bitperfect_usb_UsbDirectNative_##name

extern "C" {
JNIEXPORT jlong JNICALL JNI_USB(open)(JNIEnv *env, jobject, jint fd, jintArray candidates) {
    try {
        require(candidates != nullptr, "USB candidate list is null");
        const jsize length = env->GetArrayLength(candidates);
        std::vector<jint> values(static_cast<size_t>(length));
        env->GetIntArrayRegion(candidates, 0, length, values.data());
        auto output = std::make_shared<Output>(fd, decode(values.data(), length));
        std::lock_guard<std::mutex> lock(handlesMutex);
        const jlong id = nextHandle++;
        handles.emplace(id, std::move(output));
        return id;
    } catch (const std::exception &e) {
        report(env, e);
        return 0;
    }
}
JNIEXPORT jint JNICALL JNI_USB(chosen)(JNIEnv *env, jobject, jlong handle) {
    try { return get(handle)->chosen; } catch (const std::exception &e) { report(env, e); return -1; }
}
JNIEXPORT jint JNICALL JNI_USB(capacity)(JNIEnv *env, jobject, jlong handle) {
    try { return static_cast<jint>(get(handle)->capacityFrames()); } catch (const std::exception &e) { report(env, e); return 0; }
}
JNIEXPORT jint JNICALL JNI_USB(write)(JNIEnv *env, jobject, jlong handle, jobject buffer, jint offset, jint count) {
    try {
        auto *data = static_cast<uint8_t *>(env->GetDirectBufferAddress(buffer));
        const auto size = env->GetDirectBufferCapacity(buffer);
        require(data && offset >= 0 && count >= 0 && offset <= size && count <= size - offset, "Invalid PCM buffer");
        return get(handle)->write(data + offset, static_cast<size_t>(count));
    } catch (const std::exception &e) {
        report(env, e);
        return 0;
    }
}
JNIEXPORT void JNICALL JNI_USB(setPlaying)(JNIEnv *env, jobject, jlong handle, jboolean playing) {
    try { get(handle)->setPlaying(playing); } catch (const std::exception &e) { report(env, e); }
}
JNIEXPORT void JNICALL JNI_USB(flush)(JNIEnv *env, jobject, jlong handle) {
    try { get(handle)->flush(); } catch (const std::exception &e) { report(env, e); }
}
JNIEXPORT jlong JNICALL JNI_USB(frames)(JNIEnv *env, jobject, jlong handle) {
    try { return static_cast<jlong>(get(handle)->frames()); } catch (const std::exception &e) { report(env, e); return 0; }
}
JNIEXPORT jbyteArray JNICALL JNI_USB(control)(JNIEnv *env, jobject, jlong handle, jboolean input, jint request,
                                              jint value, jint index, jbyteArray data) {
    try {
        require(data != nullptr, "USB control buffer is null");
        const jsize length = env->GetArrayLength(data);
        require(length >= 0 && length <= 1024, "Invalid USB control length");
        std::vector<uint8_t> bytes(static_cast<size_t>(length));
        env->GetByteArrayRegion(data, 0, length, reinterpret_cast<jbyte *>(bytes.data()));
        auto reply = get(handle)->control(input, request, value, index, std::move(bytes));
        auto result = env->NewByteArray(static_cast<jsize>(reply.size()));
        if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(reply.size()),
                                            reinterpret_cast<const jbyte *>(reply.data()));
        return result;
    } catch (const std::exception &e) {
        report(env, e);
        return nullptr;
    }
}
JNIEXPORT void JNICALL JNI_USB(close)(JNIEnv *, jobject, jlong handle) {
    std::shared_ptr<Output> output;
    {
        std::lock_guard<std::mutex> lock(handlesMutex);
        auto it = handles.find(handle);
        if (it == handles.end()) return;
        output = std::move(it->second);
        handles.erase(it);
    }
    output->close();
}
}
