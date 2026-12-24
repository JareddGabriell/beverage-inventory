package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test

class WhatsAppLinkTest {

    @Test
    fun `the link carries the number and the text`() {
        assertThat(WhatsAppLink.of("5511900000000", "Obrigado"))
            .isEqualTo("https://wa.me/5511900000000?text=Obrigado")
    }

    @Test
    fun `only the digits of the number are kept`() {
        assertThat(WhatsAppLink.of("+55 (11) 90000-0000", "Obrigado"))
            .isEqualTo("https://wa.me/5511900000000?text=Obrigado")
    }

    @Test
    fun `the characters next to the digits are not digits`() {
        assertThat(WhatsAppLink.of("tel/55:11 9000a", "Obrigado"))
            .isEqualTo("https://wa.me/55119000?text=Obrigado")
    }

    @Test
    fun `a supplier without a number gets a link without one`() {
        assertThat(WhatsAppLink.of(null, "Obrigado")).isEqualTo("https://wa.me/?text=Obrigado")
    }

    @Test
    fun `a number without digits counts as no number`() {
        assertThat(WhatsAppLink.of(" - ", "Obrigado")).isEqualTo("https://wa.me/?text=Obrigado")
    }

    @Test
    fun `spaces are encoded as percent 20, not plus`() {
        assertThat(WhatsAppLink.of(null, "a b")).isEqualTo("https://wa.me/?text=a%20b")
    }

    @Test
    fun `text outside ASCII is percent-encoded as UTF-8`() {
        assertThat(WhatsAppLink.of(null, "Olá •")).isEqualTo("https://wa.me/?text=Ol%C3%A1%20%E2%80%A2")
    }

    @Test
    fun `characters that mean something in a URL are encoded`() {
        assertThat(WhatsAppLink.of(null, "1+1&x=%#?/"))
            .isEqualTo("https://wa.me/?text=1%2B1%26x%3D%25%23%3F%2F")
    }

    @Test
    fun `unreserved characters are kept as they are`() {
        val unreserved = "ABCXYZabcxyz0189-._~"

        assertThat(WhatsAppLink.of(null, unreserved)).isEqualTo("https://wa.me/?text=$unreserved")
    }

    @Test
    fun `the characters next to the unreserved ranges are encoded`() {
        assertThat(WhatsAppLink.of(null, "/:@[`{"))
            .isEqualTo("https://wa.me/?text=%2F%3A%40%5B%60%7B")
    }

    @Test
    fun `the approved message is encoded line by line`() {
        val text = "Olá! Segue o pedido de bebidas do restaurante (24/12/2026):\n" +
            "• Agua sem gas 500 ml: 36 un\n" +
            "Obrigado!"

        assertThat(WhatsAppLink.of("5511900000000", text)).isEqualTo(
            "https://wa.me/5511900000000?text=" +
                "Ol%C3%A1%21%20Segue%20o%20pedido%20de%20bebidas%20do%20restaurante%20%2824%2F12%2F2026%29%3A%0A" +
                "%E2%80%A2%20Agua%20sem%20gas%20500%20ml%3A%2036%20un%0A" +
                "Obrigado%21",
        )
    }
}
