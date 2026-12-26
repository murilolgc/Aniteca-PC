import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    kotlin("plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.1"
}

group = "app.aniteca"
version = "1.14.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // núcleo igual ao do celular (busca nos sites, nuvem): mesmas versões do app Android
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("org.json:json:20240303")   // no Android o org.json já vem no sistema; no PC precisa vir junto
    implementation("uk.co.caprica:vlcj:4.8.3")   // player de vídeo dentro do app (usa o VLC instalado no computador)
}

compose.desktop {
    application {
        mainClass = "app.aniteca.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Aniteca"
            packageVersion = "1.14.0"
            description = "Aniteca para PC: busca, biblioteca e progresso sincronizados com o celular"
            vendor = "Aniteca"
            modules("java.net.http", "java.prefs", "java.naming", "java.management", "jdk.crypto.ec", "jdk.unsupported", "jdk.charsets", "jdk.localedata")
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))   // o VLC entra aqui (resources/windows/vlc)
            windows {
                menu = true
                iconFile.set(project.file("icons/aniteca.ico"))
                shortcut = true
                upgradeUuid = "6f3b1c52-9a4e-4d0b-8c1e-2a7d5b9e4f10"
            }
            linux { shortcut = true; iconFile.set(project.file("icons/aniteca.png")) }
        }
    }
}
