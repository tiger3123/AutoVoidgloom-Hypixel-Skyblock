package local.voidgloom.core;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record Frame(int version, UUID session, long tick, String player, List<Body> bodies,
                    List<Label> labels, List<Signal> signals) {
    public static final int VERSION = 1;

    public Frame {
        if (version != VERSION || tick < 0 || tick > Long.MAX_VALUE - 1000) {
            throw new IllegalArgumentException("Unsupported replay version or invalid tick");
        }
        Objects.requireNonNull(session);
        if (player == null || player.isBlank()) throw new IllegalArgumentException("Missing player");
        bodies = List.copyOf(bodies);
        labels = List.copyOf(labels);
        signals = List.copyOf(signals);
    }

    public record Position(double x, double y, double z) {
        public Position {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("Non-finite position");
            }
        }

        public double horizontalDistance(Position other) {
            return Math.hypot(x - other.x, z - other.z);
        }

        public double distance(Position other) {
            return Math.hypot(horizontalDistance(other), y - other.y);
        }
    }

    public record Body(UUID id, Position feet, boolean holdingBeacon, boolean mounted) {
        public Body {
            Objects.requireNonNull(id);
            Objects.requireNonNull(feet);
        }
    }

    public enum LabelSource { ENTITY, ARMOR_STAND, TEXT_DISPLAY }

    public record Label(UUID id, UUID subject, Position position, LabelSource source, String text) {
        public Label {
            Objects.requireNonNull(id);
            Objects.requireNonNull(position);
            Objects.requireNonNull(source);
            Objects.requireNonNull(text);
        }
    }

    public enum SignalKind {
        GLYPH_FLYING, GLYPH_LANDED, GLYPH_MISSING, GLYPH_RESOLVED,
        HEAD_PRESENT, HEAD_MISSING, HEAD_CLEARED,
        RADIATION_STARTED, RADIATION_ENDED, SUCCESS, FAILED
    }

    public record Signal(SignalKind kind, UUID boss, UUID subject, Position position) {
        public Signal {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(boss);
            switch (kind) {
                case GLYPH_FLYING, GLYPH_LANDED, GLYPH_MISSING, GLYPH_RESOLVED,
                     HEAD_PRESENT, HEAD_MISSING, HEAD_CLEARED -> Objects.requireNonNull(subject);
                default -> { }
            }
            if (kind == SignalKind.GLYPH_LANDED) Objects.requireNonNull(position);
        }
    }
}
