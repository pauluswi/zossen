#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_PID=""
FRONTEND_PID=""
MAVEN_TEMP_DIR=""

cleanup() {
    trap - INT TERM EXIT

    if [[ -n "$MAVEN_TEMP_DIR" && -d "$MAVEN_TEMP_DIR" ]]; then
        rm -rf -- "$MAVEN_TEMP_DIR"
    fi

    if [[ -n "$FRONTEND_PID" ]] && kill -0 "$FRONTEND_PID" 2>/dev/null; then
        kill "$FRONTEND_PID" 2>/dev/null || true
        wait "$FRONTEND_PID" 2>/dev/null || true
    fi

    if [[ -n "$BACKEND_PID" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
        kill "$BACKEND_PID" 2>/dev/null || true
        wait "$BACKEND_PID" 2>/dev/null || true
    fi
}

fail() {
    printf 'Error: %s\n' "$1" >&2
    exit 1
}

trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

cd "$ROOT_DIR"

for command_name in node npm curl; do
    command -v "$command_name" >/dev/null 2>&1 || fail "$command_name is required but was not found on PATH."
done

MAVEN_VERSION="3.9.12"
if command -v mvn >/dev/null 2>&1; then
    MAVEN_EXECUTABLE="$(command -v mvn)"
else
    MAVEN_HOME="${XDG_CACHE_HOME:-$HOME/.cache}/zossen/apache-maven-$MAVEN_VERSION"
    MAVEN_EXECUTABLE="$MAVEN_HOME/bin/mvn"

    if [[ ! -x "$MAVEN_EXECUTABLE" ]]; then
        printf 'Maven is not installed; downloading Maven %s for this user...\n' "$MAVEN_VERSION"
        MAVEN_TEMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/zossen-maven.XXXXXX")"
        curl --fail --location --silent --show-error \
            "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$MAVEN_VERSION/apache-maven-$MAVEN_VERSION-bin.tar.gz" \
            --output "$MAVEN_TEMP_DIR/apache-maven.tar.gz" \
            || fail "Could not download Maven. Check your internet connection and retry."
        tar -xzf "$MAVEN_TEMP_DIR/apache-maven.tar.gz" -C "$MAVEN_TEMP_DIR" \
            || fail "Could not extract the Maven download."
        mkdir -p "$(dirname -- "$MAVEN_HOME")"
        mv "$MAVEN_TEMP_DIR/apache-maven-$MAVEN_VERSION" "$MAVEN_HOME"
    fi
fi

JAVA_EXECUTABLE=""
JAVA_MAJOR_VERSION=""

check_java_candidate() {
    local candidate="$1"
    local version_output
    local major_version

    [[ -x "$candidate" ]] || return 1
    version_output="$("$candidate" -version 2>&1 | head -n 1)"
    major_version="$(printf '%s\n' "$version_output" | sed -E 's/.*version "([0-9]+).*/\1/')"
    [[ "$major_version" =~ ^[0-9]+$ ]] || return 1
    (( major_version >= 25 )) || return 1

    JAVA_EXECUTABLE="$candidate"
    JAVA_MAJOR_VERSION="$major_version"
}

if [[ -n "${JAVA_HOME:-}" ]]; then
    check_java_candidate "$JAVA_HOME/bin/java" || true
fi

if [[ -z "$JAVA_EXECUTABLE" ]]; then
    for candidate in \
        "$HOME"/Library/Java/JavaVirtualMachines/*/Contents/Home/bin/java \
        /Library/Java/JavaVirtualMachines/*/Contents/Home/bin/java; do
        if check_java_candidate "$candidate"; then
            break
        fi
    done
fi

if [[ -z "$JAVA_EXECUTABLE" ]] && command -v java >/dev/null 2>&1; then
    check_java_candidate "$(command -v java)" || true
fi

[[ -n "$JAVA_EXECUTABLE" ]] || fail "Java 25 or newer is required. Install JDK 25 or set JAVA_HOME to it."
export JAVA_HOME="$(cd -- "$(dirname -- "$JAVA_EXECUTABLE")/.." && pwd)"
export PATH="$JAVA_HOME/bin:$PATH"
printf 'Using Java %s from %s\n' "$JAVA_MAJOR_VERSION" "$JAVA_HOME"

if [[ ! -x "$ROOT_DIR/backoffice-ui/node_modules/.bin/vite" ]]; then
    printf 'Installing frontend dependencies with npm ci...\n'
    (cd "$ROOT_DIR/backoffice-ui" && npm ci)
fi

printf 'Starting Zossen backend...\n'
"$MAVEN_EXECUTABLE" -pl backend spring-boot:run &
BACKEND_PID=$!

printf 'Waiting for backend health check'
for ((attempt = 1; attempt <= 60; attempt++)); do
    if curl --silent --fail http://localhost:8080/actuator/health >/dev/null; then
        printf ' ready\n'
        break
    fi

    if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
        fail "Backend stopped before becoming healthy. See the Maven output above."
    fi

    if [[ "$attempt" -eq 60 ]]; then
        fail "Backend did not become healthy within 60 seconds."
    fi

    printf '.'
    sleep 1
done

printf 'Starting Backoffice UI at http://localhost:5173\n'
(cd "$ROOT_DIR/backoffice-ui" && exec ./node_modules/.bin/vite --host 127.0.0.1 --strictPort) &
FRONTEND_PID=$!

wait "$FRONTEND_PID"
