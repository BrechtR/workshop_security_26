package be.splynter.craftcode.pdf;

/** The result: where it goes in blob storage, and the bytes. */
public record PdfDocument(String path, byte[] content) {
}
