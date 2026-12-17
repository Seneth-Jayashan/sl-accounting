import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

val desktopVer = System.getenv("ADMIN_DESKTOP_VERSION") ?: "1.0.0"
val desktopCode = System.getenv("ADMIN_DESKTOP_VERSION_CODE")?.toIntOrNull() ?: 100
val rootUrl = System.getenv("SLA_ROOT_URL") ?: "https://kalumwaduge.com/"
val apiUrl = System.getenv("SLA_API_BASE_URL") ?: "https://kalumwaduge.com/api/v1/"

val generatedSrcDir = layout.buildDirectory.dir("generated/source/buildinfo")
val generateBuildInfo by tasks.registering {
    val outDir = generatedSrcDir.get().asFile
    outputs.dir(outDir)
    doLast {
        val pkgDir = File(outDir, "com/slaccounting/desktop/admin").apply { mkdirs() }
        File(pkgDir, "BuildInfo.kt").writeText(
            """
            package com.slaccounting.desktop.admin
            object BuildInfo {
                const val VERSION_CODE = $desktopCode
                const val VERSION_NAME = "$desktopVer"
                const val ROOT_URL = "$rootUrl"
                const val API_URL = "$apiUrl"
            }
            """.trimIndent()
        )
    }
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(generateBuildInfo)
}

dependencies {
    implementation(project(":shared"))
}

kotlin {
    jvmToolchain(21)
}

compose.desktop {
    application {
        mainClass = "com.slaccounting.desktop.admin.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "SL Accounting Admin"
            packageVersion = desktopVer
            vendor = "SL Accounting"
            windows {
                menuGroup = "SL Accounting Admin"
                upgradeUuid = "3c2c0e60-2a6e-4d58-8b2f-200000000002"
                iconFile.set(rootProject.file("icons/app-icon.ico"))
            }
            macOS {
                bundleID = "com.slaccounting.desktop.admin"
                iconFile.set(rootProject.file("icons/app-icon.icns"))
            }
            linux {
                packageName = "sl-accounting-admin"
                iconFile.set(rootProject.file("icons/app-icon.png"))
            }
        }
    }
}

