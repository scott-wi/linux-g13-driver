package com.booker.g13;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;

/** Read Windows RT_ICON resources as data, including PNG and uncompressed color bitmaps. */
final class ExecutableIcon {
    private final FileChannel file;
    private final long section;
    private final long size;
    private final int base;

    private ExecutableIcon(FileChannel file, long section, long size, int base) {
        this.file = file;
        this.section = section;
        this.size = size;
        this.base = base;
    }

    static BufferedImage read(Path path) throws IOException {
        try (FileChannel file = FileChannel.open(path)) {
            var dos = bytes(file, 0, 64);
            if (dos.getShort(0) != 0x5a4d) return null;
            long pe = Integer.toUnsignedLong(dos.getInt(60));
            var header = bytes(file, pe, 24);
            if (header.getInt(0) != 0x4550) return null;
            int sections = Short.toUnsignedInt(header.getShort(6));
            int optionalSize = Short.toUnsignedInt(header.getShort(20));
            var optional = bytes(file, pe + 24, optionalSize);
            if (optionalSize < 136 || sections > 96) return null;
            int directories = switch (optional.getShort(0)) {
                case 0x10b -> 96;
                case 0x20b -> 112;
                default -> -1;
            };
            if (directories < 0 || optional.getInt(directories - 4) < 3) return null;
            int base = optional.getInt(directories + 16); // Resource table RVA
            if (base == 0) return null;
            var table = bytes(file, pe + 24 + optionalSize, sections * 40);
            for (int offset = 0; offset < table.limit(); offset += 40) {
                long delta = Integer.toUnsignedLong(base) - Integer.toUnsignedLong(table.getInt(offset + 12));
                long length = Integer.toUnsignedLong(table.getInt(offset + 16));
                if (delta < 0 || delta >= length) continue;
                long start = Integer.toUnsignedLong(table.getInt(offset + 20)) + delta;
                return new ExecutableIcon(file, start, length - delta, base).bestIcon();
            }
            return null;
        }
    }

    private static ByteBuffer bytes(FileChannel file, long position, int length) throws IOException {
        ByteBuffer data = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        while (data.hasRemaining())
            if (file.read(data, position + data.position()) <= 0) throw new IOException("Incomplete executable.");
        return data.flip();
    }

    private ByteBuffer resource(int offset, int length) throws IOException {
        if (offset < 0 || length < 0 || length > 1024 * 1024 || offset + (long) length > size)
            throw new IOException("Invalid executable resource.");
        return bytes(file, section + offset, length);
    }

    private ByteBuffer entries(int directory) throws IOException {
        var header = resource(directory, 16);
        int count = Short.toUnsignedInt(header.getShort(12)) + Short.toUnsignedInt(header.getShort(14));
        return resource(directory + 16, Math.min(count, 256) * 8);
    }

    private BufferedImage bestIcon() throws IOException {
        // Resource directories are grouped by type, icon ID, then language.
        var types = entries(0);
        for (int i = 0; i < types.limit(); i += 8) {
            if (types.getInt(i) != 3 || types.getInt(i + 4) >= 0) continue;
            var icons = entries(types.getInt(i + 4) & Integer.MAX_VALUE);
            BufferedImage best = null;
            for (int j = 0; j < Math.min(icons.limit(), 24 * 8); j += 8) {
                if (icons.getInt(j + 4) >= 0) continue;
                var languages = entries(icons.getInt(j + 4) & Integer.MAX_VALUE);
                if (languages.limit() < 8) continue;
                var data = resource(languages.getInt(4), 16);
                int length = data.getInt(4);
                if (length < 40 || length > 1024 * 1024) continue;
                var icon = resource(data.getInt(0) - base, length);
                if (icon.getInt(0) == 0x474e5089) return ProfileStore.readIcon(icon.array());
                if (icon.getInt(0) != 40 || icon.getInt(16) != 0) continue;
                int width = icon.getInt(4);
                if (width < 1 || width > 512 || icon.getInt(8) != width * 2
                        || best != null && best.getWidth() >= width) continue;
                BufferedImage image = bitmap(icon, width);
                if (image != null) best = image;
            }
            return best == null ? null : ProfileStore.readIcon(best);
        }
        return null;
    }

    private static BufferedImage bitmap(ByteBuffer data, int side) {
        int bits = data.getShort(14);
        if (bits != 32 && bits != 24) return null;
        int stride = (side * bits + 31) / 32 * 4;
        int mask = 40 + side * stride;
        int maskStride = (side + 31) / 32 * 4;
        if (mask > data.limit()) return null;
        boolean alpha = false;
        if (bits == 32) {
            for (int i = 43; i < mask; i += 4)
                if (data.get(i) != 0) { alpha = true; break; }
        }
        boolean hasMask = mask + side * maskStride <= data.limit();
        var image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                int offset = 40 + y * stride + x * (bits / 8);
                int color;
                if (alpha) color = data.getInt(offset);
                else {
                    boolean transparent = hasMask && (data.get(mask + y * maskStride + x / 8) & (128 >> (x % 8))) != 0;
                    color = (transparent ? 0 : 0xff000000) | (data.get(offset) & 255)
                            | ((data.get(offset + 1) & 255) << 8) | ((data.get(offset + 2) & 255) << 16);
                }
                image.setRGB(x, side - y - 1, color);
            }
        }
        return image;
    }
}
