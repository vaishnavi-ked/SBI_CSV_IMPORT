/*
 * Copyright (c) 2026 Vaishnavi. All Rights Reserved.
 */
import com.tridium.gradle.plugins.grunt.task.GruntBuildTask
import com.tridium.gradle.plugins.module.util.ModulePart.RuntimeProfile.*

plugins {
  // The Niagara Module plugin configures the "moduleManifest" extension and the
  // "jar" and "moduleTestJar" tasks.
  id("com.tridium.niagara-module")

  id("com.tridium.niagara-grunt")
  
    // The signing plugin configures the correct signing of modules. It requires
    // that the plugin also be applied to the root project.
    id("com.tridium.niagara-signing")

    // Configures JaCoCo for the "niagaraTest" task of this module.
    id("com.tridium.niagara-jacoco")

    // The Annotation processors plugin adds default dependencies on "Tridium:nre"
    // for the "annotationProcessor" and "moduleTestAnnotationProcessor"
    // configurations by creating a single "niagaraAnnotationProcessor"
    // configuration they extend from. This value can be overridden by explicitly
    // declaring a dependency for the "niagaraAnnotationProcessor" configuration.
    id("com.tridium.niagara-annotation-processors")

    // The niagara_home repositories convention plugin configures !bin/ext and
    // !modules as flat-file Maven repositories so that projects in this build can
    // depend on already-installed Niagara modules.
    id("com.tridium.convention.niagara-home-repositories")
    
}

description = "Module For CSV Import"

moduleManifest {
  moduleName.set("sbicsvimport")
  runtimeProfile.set(ux)
}

// See documentation at module://docDeveloper/doc/build.html#dependencies for the supported
// dependency types
dependencies {
  api("Tridium:js-ux")
  nre(":nre")
  api(":baja")
  api(":history-rt")
  api(":web-rt")
  api(":box-rt")
  api(":bql-rt")
  api(":alarm-rt")
  api(":driver-rt")
//  api(":workbench-wb")
//  api(":wiresheet-wb")
//  api(":wiresheet-ux")
//  api(":webChart-rt")
//  api(":webChart-ux")

  implementation("org.owasp.encoder:encoder:1.4.0")
  compileOnly("javax.servlet:javax.servlet-api:3.1.0")
}

tasks.named<Jar>("jar") {
  from("src") {
    include("rc/")
  }
}

tasks.named<Jar>("moduleTestJar") {
  from("srcTest") {
    include("rc/")
  }
}

tasks.named<GruntBuildTask>("gruntBuild") {
  tasks("babel:dist", "copy:dist", "requirejs")
}

tasks.named<Jar>("jar") {
  println("=== JAR CONFIGURATION RUNNING ===")
  println("Including files from src/WEB-INF/")
  from("src") {
    include ("WEB-INF/*.xml")
  }
}