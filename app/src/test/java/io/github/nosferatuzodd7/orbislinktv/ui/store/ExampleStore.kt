package io.github.nosferatuzodd7.orbislinktv.ui.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.store.CatalogueApp
import io.github.nosferatuzodd7.orbislinktv.store.Installed
import io.github.nosferatuzodd7.orbislinktv.store.PackageApp
import io.github.nosferatuzodd7.orbislinktv.store.StoreContents
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreList
import io.github.nosferatuzodd7.orbislinktv.store.inStoreOrder
import io.github.nosferatuzodd7.orbislinktv.store.storeRows
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5

// Made-up homebrew (no real app, author or ID), through the Store's own rows, as its stores would list them.
internal fun examplePackage(id: String, name: String, version: String = "1.0", type: String = "Homebrew", description: String = "", author: String = "Exemplo Dev", size: String = "4.2 MB", firmware: String = "all") =
    PackageApp(id, name, description, author, version, size, type, firmware, "", "https://api.pkg-zone.com/download.php?tid=$id", "", "", "", "")

internal fun exampleFolder(id: String, name: String, version: String = "1.0", kind: String = "app", author: String = "Exemplo Dev", available: Boolean = true, contentVersion: String = "01.000.000", downloads: Long = -1, sharesId: Boolean = false) =
    CatalogueApp(id, name, kind, author, version, contentVersion, available, available, 9_437_184, "", downloads, sharesId)

/** An update, one up to date, a long name, a long author, no description: what a PS4 finds at PKG-Zone. */
internal val ExamplePackages = listOf(
    examplePackage("LAPY00000", "Jogo de Exemplo", "1.2", "Homebrew Game", "Um pequeno jogo homebrew feito para testes: move a esfera e apanha as estrelas.", "PlayerOne", "26 MB"),
    examplePackage("LAPY00001", "Leitor de Exemplo", "0.9", "Media", "Reproduz vídeo e música de uma pen USB.", "PlayerOne", "12 MB"),
    examplePackage("LAPY00002", "Explorador de Exemplo: A Viagem – Edição Total", "2.1", "Utility", LONG_WORDS, "PlayerOne, Exemplo Dev, a Equipa de Exemplo e outros quatro"),
    examplePackage("LAPY00003", "Relógio de Exemplo", type = "Utility", size = "1 MB"),
    examplePackage("LAPY00004", "Emulador de Exemplo", "3.0", "Emulator", "Corre homebrew feito para sistemas antigos.", size = "9 MB"),
    examplePackage("LAPY00005", "Tema de Exemplo", type = "Theme", description = "Um tema escuro com uma órbita lenta.", size = "3 MB"),
    examplePackage("LAPY00006", "Puzzle de Exemplo", "1.4", "Homebrew Game", "Caem blocos, somem-se linhas.", size = "7 MB"),
)

private const val LONG_WORDS = "Mostra as pastas da própria consola, só para leitura. Abre imagens, texto e música no lugar, lembra-se da pasta onde ficou, " +
    "ordena por nome, data ou tamanho e copia para uma pen USB quando lhe pedes. Também lista as pastas escondidas, diz quanto espaço resta e procura " +
    "por nome em todas as pastas abaixo da que está aberta. Feito para testar como se corta uma descrição longa antes de empurrar os botões para fora do ecrã."

internal val ExampleDownloads = mapOf("LAPY00000" to 900L, "LAPY00001" to 800, "LAPY00002" to 700, "LAPY00003" to 600, "LAPY00004" to 500, "LAPY00005" to 400)

internal val OnThePs4 = Installed(packages = mapOf("LAPY00000" to "1.1", "LAPY00001" to "0.9"))

internal fun ps4Contents(installed: Installed? = OnThePs4, packages: StoreList<PackageApp> = StoreList(ExamplePackages), catalogue: StoreList<CatalogueApp> = StoreList(emptyList())) =
    contents(packages, catalogue, installed, isPs5 = false)

internal fun ps5Contents(packages: StoreList<PackageApp> = StoreList(ExamplePs5Packages), catalogue: StoreList<CatalogueApp> = StoreList(ExampleFolders)) =
    contents(packages, catalogue, Installed(folders = mapOf("PPSA99999" to "01.000.000")), isPs5 = true)

private fun contents(packages: StoreList<PackageApp>, catalogue: StoreList<CatalogueApp>, installed: Installed?, isPs5: Boolean) =
    StoreContents(storeRows(catalogue.apps, packages.apps, installed, isPs5, counts = ExampleDownloads).inStoreOrder(), catalogue, packages)

internal val ExamplePs5Packages = listOf(
    examplePackage("LAPY00000", "Jogo de Exemplo", "1.2", "Homebrew Game", "Um pequeno jogo homebrew feito para testes: move a esfera e apanha as estrelas.", "PlayerOne", "26 MB", "ps5"),
    examplePackage("LAPY00001", "Leitor de Exemplo", "0.9", "Media", "Reproduz vídeo e música de uma pen USB.", "PlayerOne", "12 MB"),
)
internal val ExampleFolders = listOf(
    exampleFolder("PPSA99999", "Loja de Exemplo", "1.3", "tool", contentVersion = "01.000.001", downloads = 850),
    exampleFolder("PPSA99998", "Mapa de Exemplo", "2.0", downloads = 120),
    exampleFolder("ANDL00000", "Android de Exemplo", "1.0", "game", downloads = 640),
    exampleFolder("PPSA99997", "Rádio de Exemplo", "0.4", "media", available = false),
    exampleFolder("PPSA99996", "Xadrez de Exemplo", "1.1", "game"),
)

internal fun <T> failed(failure: io.github.nosferatuzodd7.orbislinktv.store.StoreFailure) = StoreList<T>(emptyList(), error = StoreException(failure))

/** One console for each thing that the page of several consoles may say of an app before it goes there. */
internal fun severalRows(): List<SeveralRow> {
    fun console(at: Int, name: String, isPs5: Boolean = true) = Ps5.copy(id = "0A1B2C3D4E0$at", name = name, address = "192.0.2.3$at", isPs5 = isPs5)
    fun app(installed: Installed?, isPs5: Boolean = true) = storeRows(listOf(ExampleFolders[0]), emptyList(), installed, isPs5).single()
    return listOf(
        SeveralRow(console(1, "Sala"), app(Installed(folders = mapOf("PPSA99999" to "01.000.001")))),
        SeveralRow(console(2, "Quarto"), app(Installed())),
        SeveralRow(console(3, "Sótão"), app(Installed(folders = mapOf("PPSA99999" to "01.000.000")))),
        SeveralRow(console(4, "Cave", isPs5 = false), app(Installed(), isPs5 = false)),
        SeveralRow(console(5, "Garagem"), why = R.string.hbstore_several_off),
        SeveralRow(console(6, "Escritório"), app(null)),
        SeveralRow(console(7, "Cozinha")),
    )
}
