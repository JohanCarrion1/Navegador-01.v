// Template for the APK that Astra generates when a site is installed.
plugins { id("com.android.application") }

android {
    namespace = "pe.johan.shell"
    compileSdk = 35
    defaultConfig {
        applicationId = "pe.johan.astra.site.template" // replaced on the phone
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1"
    }
    lint { checkReleaseBuilds = false }
    dependenciesInfo { includeInApk = false }
}
