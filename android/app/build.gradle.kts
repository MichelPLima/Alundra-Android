import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
}

val raiz = rootProject.layout.projectDirectory.dir("..").asFile
val cache = rootProject.layout.projectDirectory.dir(".cache").asFile
val motor = raiz.resolve("psxrecomp")

/** Fonte única de cada dado: os arquivos do motor e do jogo. */
fun lerChave(arquivo: File, padrao: String) =
    Regex(padrao).find(arquivo.readText())?.groupValues?.get(1)?.trim()
        ?: throw GradleException("Não achei /$padrao/ em $arquivo (submódulos inicializados?)")

val dependencias = motor.resolve("third_party/deps.manifest")
if(!dependencias.isFile) throw GradleException("Submódulos ausentes. Veja android/README.md")
val urlSdl = lerChave(dependencias, """(https://\S*/SDL3-\S+\.tar\.gz)""")
val versaoSdl = lerChave(dependencias, """/SDL3-([0-9.]+)\.tar\.gz""")
val shaSdl = lerChave(dependencias, """(?s)SDL3-[0-9.]+\.tar\.gz.*?\b([0-9a-f]{64})\b""")
val pastaSdl = cache.resolve("SDL3-$versaoSdl")

val jogo = raiz.resolve("game.toml")

// debug = uso próprio: o jogo recompilado a partir do disco de quem compila (tools/gerar.py). Não distribua esse APK.
// release = o APK público: nenhum código do disco, o jogo roda no interpretador do motor (veja tools/nativo.py)
val nativos = mapOf("debug" to cache.resolve("apk"), "release" to cache.resolve("apk-release"))

android {
    namespace = "io.github.michelplima.alundra"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "io.github.michelplima.alundra"
        minSdk = 29
        targetSdk = 36
        // A cada release, aumente os dois. -PversaoTeste=0.0.1 faz um APK "antigo", para testar a atualização pelo app
        versionCode = 3
        versionName = findProperty("versaoTeste") as String? ?: "0.3.0"
        buildConfigField("String", "REPOSITORIO", "\"MichelPLima/Alundra-Android\"") // onde o app procura atualizações
        ndk { abiFilters += "arm64-v8a" } // o motor só tem troca de contexto para ARM64

        buildConfigField("String", "PTBR_ARQUIVO", "\"${lerChave(jogo, """bin_name = "([^"]+)"""")}\"")
        buildConfigField("long", "PTBR_TAMANHO", lerChave(jogo, """known_sizes = \[(\d+)\]""") + "L")
        buildConfigField("String", "PTBR_SHA256", "\"6b995574535530afe71d9969b19c4c09707700ae7c947ff655e89aa61cc2165b\"")
        // Definitive Edition 4.1 (USA), em inglês: o mesmo menu e o mesmo jogo da PT-BR (veja tools/nativo.py)
        buildConfigField("String", "DE_USA_ARQUIVO", "\"alundra-de41-usa.bin\"")
        buildConfigField("long", "DE_USA_TAMANHO", "565632480L")
        buildConfigField("String", "DE_USA_SHA256", "\"1f66ef5007c67aab21be02f92a46bf541bb1976b704cf919626e866d75089cd7\"")
        // Alundra (USA) (Rev 1): roda como está (game-usa.toml), e sobre ele os patches são aplicados
        buildConfigField("String", "USA_ARQUIVO", "\"alundra-usa.bin\"")
        buildConfigField("long", "USA_TAMANHO", "600359760L")
        buildConfigField("String", "USA_SHA256", "\"44fea815b5198e1f5c9336b8b531e20c6e3ae09c969168e03c224c791b28768f\"")
    }

    buildTypes {
        // A mesma chave do debug: um APK atualiza o outro sem desinstalar, o que apagaria os saves
        getByName("release") { signingConfig = signingConfigs.getByName("debug") }
    }

    buildFeatures { buildConfig = true }

    sourceSets.getByName("main") {
        // As classes Java do SDL têm que ser da mesma versão da biblioteca nativa: saem do mesmo tarball
        java.directories.add(pastaSdl.resolve("android-project/app/src/main/java").path)
    }
    for((tipo, pasta) in nativos) sourceSets.getByName(tipo) {
        jniLibs.directories.add(pasta.resolve("jniLibs").path)
        assets.directories.add(pasta.resolve("assets").path)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.tukaani:xz:1.10") // LZMA dos patches .xdelta (0BSD)
    testImplementation("junit:junit:4.13.2")
}

/** Baixa o SDL3 na versão fixada pelo motor, confere o SHA-256 e extrai em android/.cache/. */
abstract class PrepararSdl : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:Internal abstract val pasta: DirectoryProperty
    @get:Inject abstract val fs: FileSystemOperations
    @get:Inject abstract val arquivos: ArchiveOperations

    @TaskAction
    fun preparar() {
        val destino = pasta.get().asFile
        val carimbo = destino.resolve(".verificado")
        if(carimbo.isFile && carimbo.readText() == sha256.get()) return
        val tar = destino.resolveSibling("${destino.name}.tar.gz")
        tar.parentFile.mkdirs()
        URI(url.get()).toURL().openStream().use { e -> tar.outputStream().use { e.copyTo(it) } }
        val hash = MessageDigest.getInstance("SHA-256").digest(tar.readBytes()).joinToString("") { "%02x".format(it) }
        if(hash != sha256.get()) throw GradleException("SHA-256 do SDL3 não confere: $hash")
        fs.sync {
            from(arquivos.tarTree(arquivos.gzip(tar)))
            into(destino.parentFile.resolve("extraindo"))
        }
        fs.sync {
            from(destino.parentFile.resolve("extraindo/${destino.name}"))
            into(destino)
        }
        fs.delete { delete(destino.parentFile.resolve("extraindo"), tar) }
        carimbo.writeText(sha256.get())
    }
}

val prepararSdl = tasks.register<PrepararSdl>("prepararSdl") {
    url = urlSdl
    sha256 = shaSdl
    pasta = pastaSdl
    outputs.upToDateWhen { false } // a própria tarefa confere o carimbo
}

// A biblioteca nativa (CMake), mais os dados que vão em assets/. O CMake decide o que refazer.
for((tipo, pasta) in nativos) {
    val nome = tipo.replaceFirstChar { it.uppercase() }
    val compilarNativo = tasks.register<Exec>("compilarNativo$nome") {
        dependsOn(prepararSdl)
        val sdk = androidComponents.sdkComponents.sdkDirectory.get().asFile
        commandLine(listOf("python", raiz.resolve("android/tools/nativo.py").path, "--sdk", sdk.path, "--ndk", android.ndkVersion,
            "--sdl", pastaSdl.path, "--saida", pasta.path) + if(tipo == "release") listOf("--publico") else listOf())
    }
    tasks.configureEach { if(name == "pre${nome}Build") dependsOn(compilarNativo) }
}
