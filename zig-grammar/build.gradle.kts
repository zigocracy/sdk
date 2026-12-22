plugins {
	alias(libs.plugins.kotlin.jvm)
}

dependencies {
	testImplementation(libs.junit.jupiter)
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
	jvmToolchain(25)

	compilerOptions {
		freeCompilerArgs.addAll(
			"-Xcollection-literals",
			"-Xcompanion-blocks-and-extensions",
			"-opt-in=kotlin.text.unicode.ExperimentalUnicodeApi",
		)
	}
}

tasks.test {
	useJUnitPlatform()

	systemProperty("junit.jupiter.execution.parallel.enabled", "true")
	systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent")
	systemProperty("junit.jupiter.execution.parallel.mode.classes.default", "concurrent")
	systemProperty("junit.jupiter.execution.parallel.config.executor-service", "worker_thread_pool")
}