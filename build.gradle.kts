// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins { // przygotowuje wtyczki ale ich nie wlacza, dopiero modul app wlacza
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
