plugins {
    id("com.android.application") version "9.5.3" apply false
    // O AGP 9 já traz o Kotlin; este plugin liga o compilador do Compose (e fixa a versão do Kotlin).
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
