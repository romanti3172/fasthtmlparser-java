package io.github.romanti3172.fasthtmlparser;

/** A block of structured data that could not be read, even after the usual mistakes of sites were put right. */
public final class StructuredDataError {
    private final StructuredDataSource source;
    private final int position;
    private final String message;

    StructuredDataError(StructuredDataSource source, int position, String message) {
        this.source = source;
        this.position = position;
        this.message = message;
    }

    /** The kind of the block. */
    public StructuredDataSource source() {
        return source;
    }

    /** Where the block starts in the page: the index of the char of {@code <script}. */
    public int position() {
        return position;
    }

    /** What is wrong, as the JSON reader said it. */
    public String message() {
        return message;
    }

    @Override
    public String toString() {
        return source + " at " + position + ": " + message;
    }
}
