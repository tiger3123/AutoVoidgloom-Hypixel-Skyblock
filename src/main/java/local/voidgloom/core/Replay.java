package local.voidgloom.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class Replay {
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final int MAX_FRAMES = 12_000;
    private static final int MAX_LINE = 96 * 1024;
    private static final int MAX_BYTES = 16 * 1024 * 1024;

    private Replay() { }

    public static List<Frame> read(Reader source) throws IOException {
        List<Frame> frames = new ArrayList<>();
        BufferedReader reader = new BufferedReader(source);
        int bytes = 0;
        int lineNumber = 0;
        Frame previous = null;
        for (String line; (line = readLine(reader)) != null;) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Replay load cancelled");
            lineNumber++;
            bytes += lineSize(line);
            if (bytes > MAX_BYTES) throw sizeLimit();
            if (line.isBlank()) continue;
            if (frames.size() >= MAX_FRAMES) throw sizeLimit();
            try {
                Frame frame = Objects.requireNonNull(JSON.fromJson(line, Frame.class));
                requireNext(previous, frame);
                frames.add(frame);
                previous = frame;
            } catch (RuntimeException exception) {
                throw new IOException("Invalid replay at line " + lineNumber, exception);
            }
        }
        if (frames.isEmpty()) throw new IOException("Replay is empty");
        return List.copyOf(frames);
    }

    public static List<Frame> read(Path path) throws IOException {
        var attributes = Files.readAttributes(path, BasicFileAttributes.class);
        if (!attributes.isRegularFile()) throw new IOException("Replay is not a regular file");
        if (attributes.size() > MAX_BYTES) throw sizeLimit();
        try (Reader reader = Files.newBufferedReader(path)) {
            return read(reader);
        }
    }

    private static String readLine(BufferedReader reader) throws IOException {
        // Bound the allocation even for a growing file or a Reader without a known length.
        StringBuilder line = new StringBuilder();
        for (int c; (c = reader.read()) != -1;) {
            if (c == '\n') return line.toString();
            if (c == '\r') {
                reader.mark(1);
                if (reader.read() != '\n') reader.reset();
                return line.toString();
            }
            if (line.length() == MAX_LINE) throw sizeLimit();
            line.append((char) c);
        }
        return line.isEmpty() ? null : line.toString();
    }

    private static int lineSize(String line) {
        return line.getBytes(StandardCharsets.UTF_8).length + 1;
    }

    private static IOException sizeLimit() {
        return new IOException("Replay exceeds its size limit");
    }

    private static void requireNext(Frame previous, Frame frame) {
        Objects.requireNonNull(frame);
        if (previous != null && (!previous.session().equals(frame.session())
                || !previous.player().equals(frame.player()) || frame.tick() != previous.tick() + 1)) {
            throw new IllegalArgumentException("Expected a single session with consecutive ticks");
        }
    }

    public static final class Recorder implements AutoCloseable {
        private final BufferedWriter writer;
        private int frames;
        private int bytes;
        private Frame previous;

        public Recorder(Path path) throws IOException {
            Files.createDirectories(path.toAbsolutePath().getParent());
            writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
        }

        public boolean append(Frame frame) throws IOException {
            if (frames >= MAX_FRAMES) return false;
            requireNext(previous, frame);
            String line = JSON.toJson(frame);
            int size = lineSize(line);
            if (bytes + size > MAX_BYTES || line.length() > MAX_LINE) return false;
            writer.write(line);
            writer.write('\n');
            bytes += size;
            previous = frame;
            if (++frames % 20 == 0) writer.flush();
            return true;
        }

        @Override
        public void close() throws IOException {
            writer.close();
        }
    }
}
