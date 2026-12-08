pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "M3ChargeMonitor"
include(":app")
// M3DS (sous-module Git) : on réutilise uniquement le module bibliothèque.
include(":m3-design-system")
project(":m3-design-system").projectDir = file("m3ds/m3-design-system")
