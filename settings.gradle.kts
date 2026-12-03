pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "SimpleLogin"
include(":app")
include(":core:common")
include(":core:database")
include(":core:data")
include(":core:datastore")
include(":core:designsystem")
include(":core:network")
include(":core:model")
include(":core:ui")
include(":feature:accountsettings")
include(":feature:aliasactivities")
include(":feature:aliascontacts")
include(":feature:aliasdetail")
include(":feature:aliaslist")
include(":feature:auth")
include(":feature:createalias")
include(":feature:customdomains")
include(":feature:devicesettings")
include(":feature:lock")
include(":feature:mailboxes")