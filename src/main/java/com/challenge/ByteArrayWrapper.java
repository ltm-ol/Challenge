package com.challenge;

import java.util.Arrays;

public class ByteArrayWrapper {

    public byte[] bytes = new byte[10];

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        ByteArrayWrapper that = (ByteArrayWrapper) o;
        return Arrays.equals(bytes, that.bytes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bytes);
    }

    public static ByteArrayWrapper clone(ByteArrayWrapper other) {
        ByteArrayWrapper byteArrayWrapper = new ByteArrayWrapper();
        byteArrayWrapper.bytes = Arrays.copyOf(other.bytes, other.bytes.length);

        return byteArrayWrapper;
    }

    @Override
    public String toString() {
        int i = 0;
        for (; i < bytes.length; i++) {
            if (bytes[i] == '\0') break;
        }
        return new String(bytes, 0, i);
    }
}
