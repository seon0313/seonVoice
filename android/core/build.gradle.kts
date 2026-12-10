// 안드로이드 의존성이 없는 순수 Kotlin 모듈: DSP·분석·노래방 로직. JVM에서 바로 테스트한다.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

// 앱 모듈과 맞추기 위해 Java 17 바이트코드로 컴파일 (빌드 JDK는 17 이상이면 무엇이든)
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
