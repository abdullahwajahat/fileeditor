package io.github.abdullahwajahat.fileeditor.files;

/** A file operation was refused or failed. The message is shown to the player as is. */
public final class FileAccessException extends Exception {
    private static final long serialVersionUID = 1L;

    public FileAccessException(String message) {
        super(message);
    }

    public FileAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
