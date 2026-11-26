package com.repocare.backend.meal;

/**
 * Reads the EXIF orientation tag (0x0112) from a JPEG's APP1 segment. Phone cameras store the sensor's pixel order and
 * record the rotation here; re-encoding drops EXIF, so the rotation must be applied to the pixels first. Any missing,
 * malformed or out-of-range value reads as 1 (upright). Only the tag is read; no other metadata is kept.
 */
final class JpegExifOrientation {

    private static final int ORIENTATION_TAG = 0x0112;

    private JpegExifOrientation() {
    }

    static int read(byte[] jpeg) {
        try {
            return readOrientation(jpeg);
        } catch (IndexOutOfBoundsException exception) {
            return 1;
        }
    }

    private static int readOrientation(byte[] jpeg) {
        int offset = 2;
        while (offset + 4 <= jpeg.length) {
            if (u8(jpeg, offset) != 0xFF) {
                return 1;
            }
            int marker = u8(jpeg, offset + 1);
            if (marker == 0xFF) {
                offset++;
                continue;
            }
            if (marker == 0xDA || marker == 0xD9) {
                return 1;
            }
            int length = (u8(jpeg, offset + 2) << 8) | u8(jpeg, offset + 3);
            if (length < 2) {
                return 1;
            }
            int segment = offset + 4;
            if (marker == 0xE1 && length >= 8 && isExifHeader(jpeg, segment)) {
                return fromTiff(jpeg, segment + 6, Math.min(jpeg.length, offset + 2 + length));
            }
            offset += 2 + length;
        }
        return 1;
    }

    private static boolean isExifHeader(byte[] data, int offset) {
        return u8(data, offset) == 'E' && u8(data, offset + 1) == 'x' && u8(data, offset + 2) == 'i'
                && u8(data, offset + 3) == 'f' && u8(data, offset + 4) == 0 && u8(data, offset + 5) == 0;
    }

    private static int fromTiff(byte[] data, int tiff, int end) {
        boolean littleEndian;
        if (u8(data, tiff) == 'I' && u8(data, tiff + 1) == 'I') {
            littleEndian = true;
        } else if (u8(data, tiff) == 'M' && u8(data, tiff + 1) == 'M') {
            littleEndian = false;
        } else {
            return 1;
        }
        if (u16(data, tiff + 2, littleEndian) != 42) {
            return 1;
        }
        long ifd = u32(data, tiff + 4, littleEndian);
        if (ifd < 8 || tiff + ifd + 2 > end) {
            return 1;
        }
        int entries = tiff + (int) ifd;
        int count = u16(data, entries, littleEndian);
        for (int i = 0; i < count; i++) {
            int entry = entries + 2 + i * 12;
            if (entry + 12 > end) {
                return 1;
            }
            if (u16(data, entry, littleEndian) == ORIENTATION_TAG) {
                int value = u16(data, entry + 8, littleEndian);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int u8(byte[] data, int offset) {
        return Byte.toUnsignedInt(data[offset]);
    }

    private static int u16(byte[] data, int offset, boolean littleEndian) {
        return littleEndian
                ? u8(data, offset) | (u8(data, offset + 1) << 8)
                : (u8(data, offset) << 8) | u8(data, offset + 1);
    }

    private static long u32(byte[] data, int offset, boolean littleEndian) {
        long value = 0;
        for (int i = 0; i < 4; i++) {
            int shift = littleEndian ? 8 * i : 8 * (3 - i);
            value |= ((long) u8(data, offset + i)) << shift;
        }
        return value;
    }
}
