plugins {
	alias(libs.plugins.kotlin.jvm)
}

kotlin {
	jvmToolchain(25)
	explicitApi()

	compilerOptions {
		freeCompilerArgs.add("-Xcompanion-blocks-and-extensions")
	}
}