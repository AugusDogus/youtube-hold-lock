plugins { java }

val androidSdk = providers.environmentVariable("ANDROID_HOME")
    .orElse("${System.getProperty("user.home")}/Android/Sdk")
val androidJar = androidSdk.map { "$it/platforms/android-36/android.jar" }
val d8 = configurations.create("d8")

// Morphe's own extension classes already in the patched app. Compiled against, never packaged.
sourceSets.create("stubs") { java.srcDir("src/stubs/java") }
dependencies {
    d8("com.android.tools:r8:9.5.28")
    compileOnly(files(androidJar))
    "stubsCompileOnly"(files(androidJar))
    compileOnly(sourceSets["stubs"].output)
}
java { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }

tasks.register<JavaExec>("dex") {
    dependsOn(tasks.jar, "stubsClasses")
    val output = layout.buildDirectory.dir("dex")
    inputs.file(tasks.jar.flatMap { it.archiveFile })
    outputs.dir(output)
    doFirst { output.get().asFile.mkdirs() }
    classpath = d8
    mainClass = "com.android.tools.r8.D8"
    args(
        "--release", "--min-api", "26",
        "--lib", androidJar.get(),
        "--classpath", sourceSets["stubs"].output.classesDirs.singleFile,
        "--output", output.get().asFile, tasks.jar.get().archiveFile.get().asFile,
    )
}
