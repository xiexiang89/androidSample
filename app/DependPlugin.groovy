package com.midea.base.core.depend.plugin

import groovy.json.JsonSlurper
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * AGP 8 compatible Maven-to-source dependency substitution.
 *
 * Keep this file in the depend-plugin project at:
 * src/main/groovy/com/midea/base/core/depend/plugin/DependPlugin.groovy
 */
class DependPlugin implements Plugin<Project> {

    static final String TAG = '#DependPlugin'
    private final Set<String> configuredProjects = new HashSet<>()

    @Override
    void apply(Project project) {
        def file = project.rootProject.file('dependency.json')
        if (!file.isFile() || !file.canRead()) {
            println "$TAG: dependency.json is missing or unreadable"
            return
        }

        try {
            def dependencies = new JsonSlurper().parseText(file.text)
            project.allprojects { consumer ->
                dependencies.each { entry ->
                    if (!validEntry(entry) || !entry.depend) {
                        return
                    }
                    def targetPath = projectPath(entry.project as String)
                    println "$TAG: ${consumer.path}: $entry.module -> $targetPath"
                    substitute(consumer, entry.module as String, targetPath)
                    exposeImplementationDependencies(consumer, targetPath)
                }
            }
        } catch (Throwable error) {
            println "$TAG: failed to configure dependencies: $error"
        }
    }

    private void substitute(Project consumer, String module, String targetPath) {
        consumer.configurations.configureEach { configuration ->
            if (!configuration.canBeResolved) {
                return
            }
            configuration.resolutionStrategy.dependencySubstitution { substitutions ->
                substitutions.substitute(substitutions.module(module))
                        .using(substitutions.project(targetPath))
            }
        }
    }

    private void exposeImplementationDependencies(Project consumer, String targetPath) {
        if (!configuredProjects.add(targetPath)) {
            return
        }

        def target = consumer.project(targetPath)
        def configure = {
            // configureEach covers configurations already created and variant
            // configurations AGP creates after this callback runs.
            target.configurations.configureEach { outgoing ->
                if (!outgoing.canBeConsumed || !isApiElements(outgoing.name)) {
                    return
                }

                def prefix = outgoing.name.substring(
                        0, outgoing.name.length() - 'ApiElements'.length())
                def sources = prefix ? [
                        "${prefix}Implementation",
                        "${prefix}RuntimeElements",
                        "${prefix}Api"
                ] : [
                        'implementation',
                        'runtimeElements',
                        'api'
                ]

                sources.each { sourceName ->
                    def source = target.configurations.findByName(sourceName)
                    if (source != null && source != outgoing) {
                        outgoing.extendsFrom(source)
                    }
                }
            }
        }

        // These callbacks support both Android library projects and plain Java
        // library projects, regardless of plugin application order.
        target.pluginManager.withPlugin('com.android.base', configure)
        target.pluginManager.withPlugin('com.android.library', configure)
        target.pluginManager.withPlugin('java-library', configure)
        target.pluginManager.withPlugin('java', configure)
    }

    private static boolean isApiElements(String name) {
        return name == 'apiElements' || name.endsWith('ApiElements')
    }

    private static boolean validEntry(def entry) {
        return entry != null
                && entry.project != null
                && entry.project.toString().trim()
                && entry.module != null
                && entry.module.toString().trim()
    }

    private static String projectPath(String name) {
        def value = name.trim()
        return value.startsWith(':') ? value : ":$value"
    }
}
