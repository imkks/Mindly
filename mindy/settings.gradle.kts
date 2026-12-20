pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Mindy"

include(":app")
include(":core:designsystem")
include(":core:neuro")
include(":core:sensory")
include(":core:data")
include(":engine:gamehost")
include(":games:speed")
include(":games:focus")
include(":games:memory")
include(":games:flexibility")
include(":games:logic")
