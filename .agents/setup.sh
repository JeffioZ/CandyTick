#!/usr/bin/env bash
set -euo pipefail

# Resolve Android SDK directory and sdkmanager
ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
SDKMANAGER=""
if [ -x "$ANDROID_SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  SDKMANAGER="$ANDROID_SDK/cmdline-tools/latest/bin/sdkmanager"
elif command -v sdkmanager >/dev/null 2>&1; then
  SDKMANAGER="$(command -v sdkmanager)"
else
  echo "Error: Android SDK sdkmanager not found (ANDROID_HOME=${ANDROID_HOME:-unset})" >&2
  exit 1
fi

# Persist ANDROID_HOME in ~/.bashrc if not already set in the environment
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_SDK" ] && [ -f "$HOME/.bashrc" ]; then
  sed -i '/case \$- in/,/esac/d' "$HOME/.bashrc" 2>/dev/null || true
  grep -qxF "export ANDROID_HOME=\"$ANDROID_SDK\"" "$HOME/.bashrc" || echo "export ANDROID_HOME=\"$ANDROID_SDK\"" >> "$HOME/.bashrc"
fi
export ANDROID_HOME="$ANDROID_SDK"

# Accept Android SDK licenses non-interactively
{ yes || true; } | "$SDKMANAGER" --licenses >/dev/null

# Install required Android SDK platform and build-tools if missing
# Matches compileSdk = 37, compileSdkMinor = 2, and AGP 9.5.3 build-tools
missing_packages=()
[ -d "$ANDROID_SDK/platforms/android-37.2" ] || missing_packages+=("platforms;android-37.2")
[ -d "$ANDROID_SDK/build-tools/36.0.0" ] || missing_packages+=("build-tools;36.0.0")
[ -d "$ANDROID_SDK/build-tools/37.0.0" ] || missing_packages+=("build-tools;37.0.0")

if [ "${#missing_packages[@]}" -gt 0 ]; then
  "$SDKMANAGER" --install "${missing_packages[@]}"
  { yes || true; } | "$SDKMANAGER" --licenses >/dev/null
fi

# Route Maven Central through Google's official mirror when reachable to avoid
# HTTP 429 rate-limiting on repo.maven.apache.org from shared cloud VM IPs
if curl -sfI -m 5 "https://maven-central.storage-download.googleapis.com/maven2/junit/junit/4.13.2/junit-4.13.2.pom" >/dev/null 2>&1; then
  mkdir -p "$HOME/.gradle/init.d"
  cat > "$HOME/.gradle/init.d/maven-central-mirror.gradle" <<'EOF'
def mirrorUrl = "https://maven-central.storage-download.googleapis.com/maven2/"

def redirectMavenCentral = { RepositoryHandler repos ->
    repos.all { ArtifactRepository repo ->
        if (repo instanceof MavenArtifactRepository) {
            def url = repo.url?.toString() ?: ""
            if (url.startsWith("https://repo.maven.apache.org/maven2") ||
                url.startsWith("https://repo1.maven.org/maven2")) {
                repo.setUrl(mirrorUrl)
            }
        }
    }
}

beforeSettings { Settings settings ->
    redirectMavenCentral(settings.pluginManagement.repositories)
    redirectMavenCentral(settings.dependencyResolutionManagement.repositories)
}

allprojects { Project project ->
    redirectMavenCentral(project.buildscript.repositories)
    redirectMavenCentral(project.repositories)
}
EOF
fi

# Warm the Gradle wrapper and resolve compile/test dependency graphs
bash gradlew \
  :app:dependencies --configuration debugUnitTestRuntimeClasspath \
  :core:common:dependencies --configuration testRuntimeClasspath \
  --no-daemon >/dev/null
