package com.challenge;


import java.nio.MappedByteBuffer;

public class Utils {

    public static int convertToInt(byte[] bytes) {
        if (bytes[0] == '\0') return -1;

        int result = 0;
        for (int i = 0; i < bytes.length; i++) {
            byte aByte = bytes[i];
            if (aByte == '\0' || (aByte == '\r' && (i + 1) < bytes.length && bytes[i + 1] == '\0')) break;
            if (aByte < '0' || aByte > '9') {
                return -1;
            }
            result = (result << 3) + (result << 1) + (aByte - '0');
        }
        return result;
    }

    public static int convertToX100(byte[] bytes) {
        if (bytes[0] == '\0') return -1;

        int result = 0;
        int i = 0;
        int delimIndex = -1;

        for (; i < bytes.length; i++) {
            byte aByte = bytes[i];
            if (aByte == '\0' || (aByte == '\r' && (i + 1) < bytes.length && bytes[i + 1] == '\0')) break;
            if (aByte == '.') {
                delimIndex = i;
                continue;
            }
            if (aByte < '0' || aByte > '9') {
                return -1;
            }
            result = (result << 3) + (result << 1) + (aByte - '0');
        }

        if (delimIndex != -1) {
            int fracCount = i - delimIndex;
            if (fracCount == 2) result = (result << 3) + (result << 1);
            if (fracCount > 3) {
                result = (int) Math.round((result / Math.pow(10, fracCount - 3)));
            }
        } else {
            result = (result << 6) + (result << 5) + (result << 2);
        }

        return result;
    }

    public static void readLineUntil(ReadBytesContext context, char delimiter) {
        byte[] src = context.src;
        int srcOffset = context.srcOffset;
        byte[] dst = context.dst;
        int dstOffset = context.dstOffset;
        context.foundDelimiter = false;
        context.foundLineBreak = false;

        for (; srcOffset < src.length && dstOffset < dst.length; dstOffset++, srcOffset++) {
            byte readByte = src[srcOffset];
            if (readByte == '\n') {
                context.foundLineBreak = true;
                if (delimiter != '\n') {
                    break;
                }
            }
            if (readByte == delimiter) {
                context.foundDelimiter = true;
                break;
            }
            dst[dstOffset] = readByte;
        }

        context.srcOffset = srcOffset;
        context.dstOffset = dstOffset;
    }

    public static void readLineUntil(ReadBytesContext context, MappedByteBuffer buffer, char delimiter) {
        int srcOffset = context.srcOffset;
        byte[] dst = context.dst;
        int dstOffset = context.dstOffset;
        context.foundDelimiter = false;
        context.foundLineBreak = false;

        for (; srcOffset < buffer.capacity() && dstOffset < dst.length; dstOffset++, srcOffset++) {
            byte readByte = buffer.get(srcOffset);
            if (readByte == '\n') {
                context.foundLineBreak = true;
                if (delimiter != '\n') {
                    break;
                }
            }
            if (readByte == delimiter) {
                context.foundDelimiter = true;
                break;
            }
            dst[dstOffset] = readByte;
        }

        context.srcOffset = srcOffset;
        context.dstOffset = dstOffset;
    }

    public static void bypassInLineUntil(ReadBytesContext context, char delimiter) {
        byte[] src = context.src;
        int srcOffset = context.srcOffset;
        byte[] dst = context.dst;
        int dstOffset = context.dstOffset;
        context.foundDelimiter = false;
        context.foundLineBreak = false;

        for (; srcOffset < src.length && dstOffset < dst.length; dstOffset++, srcOffset++) {
            byte readByte = src[srcOffset];
            if (readByte == '\n') {
                context.foundLineBreak = true;
                if (delimiter != '\n') {
                    break;
                }
            }
            if (readByte == delimiter) {
                context.foundDelimiter = true;
                break;
            }
        }

        context.srcOffset = srcOffset;
        context.dstOffset = dstOffset;
    }

    public static void bypassInLineUntil(ReadBytesContext context, MappedByteBuffer buffer,  char delimiter) {
        int srcOffset = context.srcOffset;
        byte[] dst = context.dst;
        int dstOffset = context.dstOffset;
        context.foundDelimiter = false;
        context.foundLineBreak = false;

        for (; srcOffset < buffer.capacity() && dstOffset < dst.length; dstOffset++, srcOffset++) {
            byte readByte = buffer.get(srcOffset);
            if (readByte == '\n') {
                context.foundLineBreak = true;
                if (delimiter != '\n') {
                    break;
                }
            }
            if (readByte == delimiter) {
                context.foundDelimiter = true;
                break;
            }
        }

        context.srcOffset = srcOffset;
        context.dstOffset = dstOffset;
    }


}
