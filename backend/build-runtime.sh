#!/bin/sh
set -eu
cd "$(dirname "$0")"
mvn "$@" -B compile org.apache.maven.plugins:maven-dependency-plugin:3.6.1:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/runtime/lib
jar --create --file target/runtime/store.jar --main-class com.glowandwick.Store -C target/classes .
