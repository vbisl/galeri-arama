plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.16" apply false
}

// OneDrive'ın yüzlerce MB'lık derleme çıktısını eşitlememesi için: GALERI_BUILD_DIR tanımlıysa çıktı oraya yazılır.
System.getenv("GALERI_BUILD_DIR")?.let { dir ->
    allprojects { layout.buildDirectory.set(file("$dir/${project.name}")) }
}
