package com.gratchev.mizoine.thumbnails;

/**
 * The image of one page of one file (BACKLOG §4): a JPEG and its size in pixels.
 *
 * @param jpeg the image's bytes
 */
public record Thumbnail(byte[] jpeg, int width, int height) {
}
