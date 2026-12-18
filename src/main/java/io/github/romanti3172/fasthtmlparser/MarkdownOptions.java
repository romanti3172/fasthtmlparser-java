package io.github.romanti3172.fasthtmlparser;

/**
 * What {@code markdown()} keeps of a page besides its text.
 *
 * <pre>{@code
 * String text = doc.markdown(new MarkdownOptions().links(false).images(false)); // less to read for a language model
 * }</pre>
 */
public final class MarkdownOptions {
    static final MarkdownOptions DEFAULT = new MarkdownOptions();

    private boolean links = true;
    private boolean images = true;

    /** Links and images are written; see {@link #links(boolean)} and {@link #images(boolean)}. */
    public MarkdownOptions() {
    }

    /** Whether links are written as {@code [text](address)}. Default: true. */
    public boolean links() {
        return links;
    }

    /** Links are written as {@code [text](address)}; false keeps only their text. Returns this. */
    public MarkdownOptions links(boolean links) {
        this.links = links;
        return this;
    }

    /** Whether images are written as {@code ![alt](address)}. Default: true. */
    public boolean images() {
        return images;
    }

    /** Images are written as {@code ![alt](address)}; false leaves them out. Returns this. */
    public MarkdownOptions images(boolean images) {
        this.images = images;
        return this;
    }
}
