plugins {
	alias(libs.plugins.android.application)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.kotlin.serialization)
	alias(libs.plugins.ksp)
	alias(libs.plugins.hilt.android)
}

android {
	namespace = "com.example.cleannotes"
	compileSdk {
		version = release(37) { minorApiLevel = 1 }
	}

	defaultConfig {
		applicationId = "com.example.cleannotes"
		minSdk = 24
		targetSdk = 36

		versionCode = 17
		versionName = "1.12.0"

		testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(
				getDefaultProguardFile("proguard-android-optimize.txt"),
				"proguard-rules.pro",
			)
		}
	}
	compileOptions {
		sourceCompatibility = JavaVersion.VERSION_11
		targetCompatibility = JavaVersion.VERSION_11
	}

	sourceSets.getByName("debug").assets.srcDir(rootProject.file("design/content"))
	sourceSets.getByName("test").resources.srcDir(rootProject.file("design/content"))

	testOptions { unitTests.isIncludeAndroidResources = true }

	buildFeatures {
		aidl = true
		compose = true
	}
}

dependencies {
	implementation(libs.jsoup)
	implementation(libs.zxing.android)
	implementation(libs.okhttp)
	testImplementation(libs.okhttp.mockwebserver)
	implementation(libs.commonmark)
	implementation(libs.commonmark.tables)
	implementation(libs.commonmark.strike)
	implementation(libs.commonmark.tasks)
	implementation(libs.androidx.core.ktx)
	implementation(libs.androidx.core.splashscreen)
	implementation(libs.androidx.biometric)
	implementation(libs.androidx.fragment)
	implementation(libs.androidx.lifecycle.runtime.ktx)
	implementation(libs.androidx.activity.compose)
	implementation(platform(libs.androidx.compose.bom))
	implementation(libs.androidx.compose.ui)
	implementation(libs.androidx.compose.ui.graphics)
	implementation(libs.androidx.compose.ui.tooling.preview)
	implementation(libs.androidx.compose.material3)
	implementation(libs.androidx.compose.animation)

	// ROOM
	implementation(libs.androidx.room.runtime)
	implementation(libs.androidx.room.ktx)
	implementation(libs.androidx.compose.foundation)
	ksp(libs.androidx.room.compiler)

	// Hilt
	implementation(libs.hilt.android)
	ksp(libs.hilt.compiler)
	constraints {
		add("ksp", libs.kotlin.metadata.jvm) {
			because("Hilt 2.61 needs a metadata reader that supports the project's Kotlin version")
		}
	}

	testImplementation(libs.junit)
	testImplementation(libs.androidx.compose.ui.test.junit4)
	testImplementation(libs.robolectric)
	testImplementation(libs.kotlinx.coroutines.test)
	androidTestImplementation(libs.androidx.junit)
	androidTestImplementation(platform(libs.androidx.compose.bom))
	androidTestImplementation(libs.androidx.compose.ui.test.junit4)
	debugImplementation(libs.androidx.compose.ui.tooling)
	debugImplementation(libs.androidx.compose.ui.test.manifest)

	implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
	implementation(libs.androidx.lifecycle.runtime.compose)
	implementation(libs.androidx.lifecycle.viewmodel.navigation3)
	implementation(libs.androidx.navigation3.runtime)
	implementation(libs.androidx.navigation3.ui)
	implementation(libs.androidx.datastore.preferences)
	implementation(libs.kotlinx.serialization.json)
	implementation(libs.androidx.work.runtime.ktx)
	testImplementation(libs.androidx.work.testing)
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
	compilerOptions {
		jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
	}
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
