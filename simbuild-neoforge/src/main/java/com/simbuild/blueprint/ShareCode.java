package com.simbuild.blueprint;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Locale;

/**
 * Share codes: a saved build as one line of text ({@code SIMBUILD1:} + base64 of the gzipped build),
 * to paste in chat or Discord, or save as a {@code .simbuild} file.
 */
public final class ShareCode {
    private ShareCode() {}

    public static final String PREFIX = "SIMBUILD1:";
    /** Biggest build data a code may unpack to. */
    private static final long MAX_NBT = 1024L * 1024 * 1024;

    public static boolean looksLikeCode(String text) {
        return text != null && text.strip().toUpperCase(Locale.ROOT).startsWith(PREFIX);
    }

    public static byte[] pack(CompoundTag tag) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        return out.toByteArray();
    }

    public static CompoundTag unpack(byte[] gz) throws IOException {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(
                new java.util.zip.GZIPInputStream(new ByteArrayInputStream(gz))))) {
            return NbtIo.read(in, NbtAccounter.create(MAX_NBT));
        }
    }

    public static String encode(byte[] gz) {
        return PREFIX + Base64.getEncoder().encodeToString(gz);
    }

    /** The build in a share code. Spaces and line breaks (from chat wrapping) are ignored. */
    public static CompoundTag decode(String code) throws IOException {
        String s = code.strip();
        if (!looksLikeCode(s)) throw new IOException("not a SimBuild share code");
        s = s.substring(PREFIX.length()).replaceAll("\\s+", "");
        byte[] gz;
        try {
            gz = Base64.getDecoder().decode(s);
        } catch (IllegalArgumentException e) {
            throw new IOException("the code is damaged (was it cut off?)");
        }
        try {
            return unpack(gz);
        } catch (IOException | RuntimeException e) {
            throw new IOException("the code is damaged (was it cut off?)");
        }
    }

    /** A file name for a build. */
    public static String fileName(String name) {
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        return (slug.isEmpty() ? "build" : slug) + ".simbuild";
    }
}
