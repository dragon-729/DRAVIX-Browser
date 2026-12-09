pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "DRAVIX-Browser-Android"
include(":app")
// Macrobenchmarks need a real device and are only configured on request: ./gradlew -Pdravix.benchmark=true ...
if (providers.gradleProperty("dravix.benchmark").isPresent) include(":benchmark")
