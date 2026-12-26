package mx.edu.utch.melo.vcard;

/**
 * Representación de una tarjeta de contacto exportable, construida a partir de un {@code Cliente}
 * (ver VCardExportService) -- no es una entidad de base de datos, solo lo que un archivo vCard
 * necesita. {@code telefono} siempre viene ya normalizado (ver TelefonoUtil.paraVCard) y nunca es
 * null aquí: un cliente sin teléfono válido nunca llega a convertirse en VCard.
 */
public record VCard(String nombre, String telefono, String direccion, String notas) {
}
