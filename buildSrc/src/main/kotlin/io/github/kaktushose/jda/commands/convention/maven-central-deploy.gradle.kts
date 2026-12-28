package io.github.kaktushose.jda.commands.convention

import org.jreleaser.model.Active

plugins {
    `maven-publish`
    id("org.jreleaser")
}

val pullRequestBuild = !System.getenv("PR_NUMBER").isNullOrBlank()

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])

            pom {
                name.set("JDA-Commands")
                description.set("A declarative, annotation driven interaction framework for JDA")
                url.set("https://github.com/Kaktushose/jda-commands")

                licenses {
                    license {
                        name.set("The Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    }
                }

                developers {
                    developer {
                        name.set("Kaktushose")
                    }
                    developer {
                        name.set("Goldmensch")
                    }
                }

                scm {
                    connection.set("scm:git:git://github.com/kaktushose/jda-commands.git")
                    developerConnection.set("scm:git:ssh://github.com/kaktushose/jda-commands.git")
                    url.set("https://github.com/Kaktushose/jda-commands")
                }
            }
        }
    }

    repositories {
        maven {
            setUrl(layout.buildDirectory.dir("staging-deploy"))
        }
        if (pullRequestBuild) {
            maven {
                name = "PullRequest"
                setUrl(rootProject.layout.buildDirectory.dir("pr-snapshot"))
            }
        }
    }
}

tasks.withType<GenerateModuleMetadata>().configureEach {
    enabled = !pullRequestBuild
}

jreleaser {
    project {
        copyright = "Kaktushose & Goldmensch"
    }


    signing {
        active = Active.ALWAYS
        armored = true
    }

    deploy {
        maven {
            mavenCentral {
                create("release") {
                    active = Active.RELEASE
                    url = "https://central.sonatype.com/api/v1/publisher"
                    stagingRepository("build/staging-deploy")
                    setStage("UPLOAD")
                }
            }
            nexus2 {
                create("snapshot") {
                    active = Active.SNAPSHOT
                    url = "https://central.sonatype.com/api/v1/publisher"
                    snapshotUrl = "https://central.sonatype.com/repository/maven-snapshots/"
                    applyMavenCentralRules = true
                    snapshotSupported = true
                    closeRepository = true
                    releaseRepository = true
                    stagingRepository("build/staging-deploy")
                }
            }
        }
    }
}

tasks.jreleaserDeploy {
    dependsOn(tasks.publish)
}