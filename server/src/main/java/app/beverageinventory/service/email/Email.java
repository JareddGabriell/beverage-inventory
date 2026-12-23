package app.beverageinventory.service.email;

/** A plain-text email, before it has a recipient. */
public record Email(String subject, String text) {
}
