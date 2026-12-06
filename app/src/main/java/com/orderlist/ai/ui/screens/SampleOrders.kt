package com.orderlist.ai.ui.screens

/** Example order used by the "Isi contoh" button and by the documentation. */
object SampleOrders {
    val whatsAppSample: String = """
        ♥️SANDAL CROSS 7 CM
        ✨BLUE
        36 - 37 = 1
        ✨ Burgandy
        34 - 35 = 1
        36 - 37 = 2
        ✨ BEIGE
        36 - 37 = 1
        40 - 41 = 1
        ✨Nude / Khaki
        36 - 37 = 1
        ✨Putih
        38 - 39 = 1
        40 - 41 = 1
        ❤️SANDAL CROCS ANAK POLKA
        ✨TOSCA
        34-35 = 1
        ❤️SANDAL CROCS GESPER CEPER
        ✨PINK
        38 - 39 = 1
    """.trimIndent()

    /**
     * The way most shops actually write: the model title is a plain phrase
     * ("gesper tinggi", "croc basic") and there are no emoji markers at all.
     */
    val freeFormSample: String = """
        gesper tinggi
        hitam 37-38 = 2
        cream 39 = 1
        croc basic
        nude 36 = 1
        susu 37-38 = 2
        sandal jepit
        coksu
        38 = 1
        39 = 2
    """.trimIndent()
}
