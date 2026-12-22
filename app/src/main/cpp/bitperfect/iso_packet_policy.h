#pragma once

#include <cstddef>

namespace lilybloom::usb {

struct IsoPacketView {
    bool completed;
    bool outbound;
    unsigned length;
    unsigned actual;
};

inline bool packetCompleted(const IsoPacketView &packet) {
    return packet.completed && packet.actual <= packet.length;
}

inline bool packetShort(const IsoPacketView &packet) {
    return packet.outbound && packet.actual < packet.length;
}

inline std::size_t packetUnsentOffset(const IsoPacketView &packet,
                                      std::size_t packetStart) {
    return packetStart + packet.actual;
}

inline std::size_t packetUnsentLength(const IsoPacketView &packet) {
    return packet.length > packet.actual ? packet.length - packet.actual : 0;
}

inline std::size_t packetMusicBytes(const IsoPacketView &packet,
                                    std::size_t packetStart,
                                    std::size_t musicBytes) {
    if (packetStart >= musicBytes) return 0;
    const std::size_t sent = packet.actual < packet.length ? packet.actual : packet.length;
    const std::size_t remaining = musicBytes - packetStart;
    return sent < remaining ? sent : remaining;
}

}
