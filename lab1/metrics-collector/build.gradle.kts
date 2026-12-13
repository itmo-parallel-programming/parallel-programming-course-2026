plugins {
    application
}

group = "org.labs"
version = "1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

application {
    mainClass = "org.labs.Main"
}

tasks.named<JavaExec>("run") {
    standardInput = System.`in`
}

mapOf(
    "benchmark" to "Замер пропускной способности одного коллектора (отдельная JVM на вызов)",
    "consistency" to "Стресс-тест согласованности снимков sum(buckets) == count"
).forEach { (command, summary) ->
    tasks.register<JavaExec>(command) {
        group = "lab"
        description = summary
        classpath = sourceSets.main.get().runtimeClasspath
        mainClass = application.mainClass
        doFirst { setArgs(listOf(command) + args.orEmpty()) }
    }
}
