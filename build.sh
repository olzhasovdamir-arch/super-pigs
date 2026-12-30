#!/usr/bin/env sh
set -eu
java -version
gradle --version
gradle build
printf '\nBuild output: build/libs/\n'
