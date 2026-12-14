package com.photobank.vault;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Reads one HTTP request without buffering past the end of the headers. */
final class HttpBody {
    static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;

    private HttpBody() {}

    static Request readHead(InputStream input) throws IOException {
        String requestLine = readLine(input);
        if (requestLine == null) return null;
        Map<String, String> headers = new LinkedHashMap<>();
        while (true) {
            String line = readLine(input);
            if (line == null || line.isEmpty()) break;
            int split = line.indexOf(':');
            if (split > 0) {
                headers.put(line.substring(0, split).trim().toLowerCase(Locale.US), line.substring(split + 1).trim());
            }
        }
        return new Request(requestLine, headers);
    }

    static long copyBody(InputStream input, Map<String, String> headers, OutputStream output) throws IOException {
        String encoding = headers.getOrDefault("transfer-encoding", "");
        if (encoding.toLowerCase(Locale.US).contains("chunked")) {
            return copyChunked(input, output);
        }
        String lengthHeader = headers.get("content-length");
        if (lengthHeader == null) throw new IOException("missing length");
        long length = Long.parseLong(lengthHeader.trim());
        if (length <= 0 || length > MAX_BYTES) throw new IOException("bad length");
        return copyExact(input, output, length);
    }

    private static long copyExact(InputStream input, OutputStream output, long length) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long remaining = length;
        long written = 0;
        while (remaining > 0) {
            int want = (int) Math.min(buffer.length, remaining);
            int count = input.read(buffer, 0, want);
            if (count < 0) throw new IOException("upload ended early");
            output.write(buffer, 0, count);
            remaining -= count;
            written += count;
        }
        return written;
    }

    private static long copyChunked(InputStream input, OutputStream output) throws IOException {
        long written = 0;
        while (true) {
            String sizeLine = readLine(input);
            if (sizeLine == null) throw new IOException("upload ended early");
            int semi = sizeLine.indexOf(';');
            String hex = (semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim();
            long size = Long.parseLong(hex, 16);
            if (size < 0 || written + size > MAX_BYTES) throw new IOException("bad length");
            if (size == 0) {
                while (true) {
                    String trailer = readLine(input);
                    if (trailer == null || trailer.isEmpty()) break;
                }
                if (written <= 0) throw new IOException("bad length");
                return written;
            }
            written += copyExact(input, output, size);
            String end = readLine(input);
            if (end == null) throw new IOException("upload ended early");
        }
    }

    private static String readLine(InputStream input) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (true) {
            int value = input.read();
            if (value < 0) {
                if (line.size() == 0) return null;
                break;
            }
            if (value == '\n') break;
            if (value != '\r') line.write(value);
            if (line.size() > 16 * 1024) throw new IOException("header too long");
        }
        return line.toString("ISO-8859-1");
    }

    static final class Request {
        final String line;
        final Map<String, String> headers;

        Request(String line, Map<String, String> headers) {
            this.line = line;
            this.headers = headers;
        }
    }
}
