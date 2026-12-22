#undef NDEBUG
#include "bitperfect/iso_packet_policy.h"

#include <cassert>
#include <cstddef>
#include <iostream>

using lilybloom::usb::IsoPacketView;
using lilybloom::usb::packetCompleted;
using lilybloom::usb::packetMusicBytes;
using lilybloom::usb::packetShort;
using lilybloom::usb::packetUnsentLength;
using lilybloom::usb::packetUnsentOffset;

static std::size_t transferMusicBytes(const IsoPacketView *packets, int count, std::size_t musicBytes) {
    std::size_t start = 0;
    std::size_t total = 0;
    for (int i = 0; i < count; ++i) {
        total += packetMusicBytes(packets[i], start, musicBytes);
        start += packets[i].length;
    }
    return total;
}

int main() {
    assert(packetCompleted({true, true, 192, 192}));
    assert(packetCompleted({true, true, 192, 96}));
    assert(packetCompleted({true, true, 192, 0}));
    assert(packetCompleted({true, false, 192, 96}));
    assert(!packetCompleted({false, true, 192, 96}));
    assert(!packetCompleted({true, true, 96, 192}));

    assert(packetShort({true, true, 192, 96}));
    assert(!packetShort({true, true, 192, 192}));
    assert(!packetShort({true, false, 192, 96}));
    assert(packetUnsentLength({true, true, 192, 96}) == 96);
    assert(packetUnsentOffset({true, true, 192, 96}, 384) == 480);

    const IsoPacketView full[] = {{true, true, 192, 192}, {true, true, 192, 192}};
    assert(transferMusicBytes(full, 2, 384) == 384);

    assert(transferMusicBytes(full, 2, 96) == 96);

    assert(transferMusicBytes(full, 2, 0) == 0);

    const IsoPacketView shortFirst[] = {{true, true, 192, 96}, {true, true, 192, 192}};
    assert(transferMusicBytes(shortFirst, 2, 384) == 96 + 192);

    const IsoPacketView shortPadding[] = {{true, true, 192, 192}, {true, true, 192, 0}};
    assert(transferMusicBytes(shortPadding, 2, 192) == 192);

    assert(transferMusicBytes(full, 2, 288) == 288);

    std::cout << "iso packet policy tests passed\n";
    return 0;
}
