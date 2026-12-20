# DependPlugin AGP 8.13.2 fix

The replacement source is in `DependPlugin.groovy` in this directory. It is
intended for
`/Users/xiexiang/Downloads/depend-plugin/src/main/groovy/com/midea/base/core/depend/plugin/DependPlugin.groovy`.

The important change is that AGP 8 publishes variant-specific configurations
such as `debugCompileClasspath`, `releaseCompileClasspath`,
`debugApiElements`, and `releaseApiElements`. A converted source module's
compile classpath requests runtime usage, so `B -> Maven A -> Maven B` keeps
Maven B visible to B's source code. API elements are also wired to their
implementation configuration when another source module consumes B.
