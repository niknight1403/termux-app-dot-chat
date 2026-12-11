package com.nexusforge.ide

/** Fixed Termux packages only. No chat text, download URLs or plugin code enters this script. */
internal object DotToolMaintenance {
    private const val HOUR = 60 * 60 * 1000L
    const val TOOLSET_VERSION = 1
    const val MIN_FREE_BYTES = 3L * 1024 * 1024 * 1024
    val packages = listOf(
        "git", "gh", "curl", "wget", "openssh", "dnsutils", "python", "python-pip", "nodejs", "npm",
        "clang", "make", "cmake", "pkg-config", "openjdk-17", "rust", "golang",
        "ffmpeg", "imagemagick", "sqlite", "ripgrep", "jq", "findutils", "nano", "vim",
        "zip", "unzip", "tar", "rsync", "file", "tree", "bash", "shellcheck", "tmux", "proot-distro"
    )

    enum class Mode { OFF, FIRST_START, MAINTENANCE }

    // An explicit choice in an older version still applies after updating.
    fun mode(savedMaintenance: Boolean?, installedVersion: Int): Mode = when (savedMaintenance) {
        true -> Mode.MAINTENANCE
        false -> Mode.OFF
        null -> if (installedVersion < TOOLSET_VERSION) Mode.FIRST_START else Mode.OFF
    }

    fun due(now: Long, lastAttempt: Long, lastSuccess: Long): Boolean {
        if (lastAttempt <= 0L || now < lastAttempt) return true
        val interval = if (lastSuccess >= lastAttempt) 24 * HOUR else HOUR
        return now - lastAttempt >= interval
    }

    fun isManualRequest(text: String): Boolean =
        DotNaturalChat.normalize(text).lowercase(java.util.Locale.ROOT) in setOf(
            "installiere alle werkzeuge", "installiere alle werkzeug-packs",
            "installiere alle werkzeuggruppen", "installiere alle packs", "installiere alle tools",
            "installiere alles an werkzeugen"
        )

    fun script(maintenance: Boolean = true): String = """
        set -eu
        export PATH="${'$'}PREFIX/bin"
        export DEBIAN_FRONTEND=noninteractive
        export LC_ALL=C
        unset APT_CONFIG
        umask 077
        log=$(mktemp "${'$'}TMPDIR/dot-maintenance.XXXXXX") || exit 20
        trap 'rm -f -- "${'$'}log"' EXIT
        apt_safe() {
          "${'$'}PREFIX/bin/apt-get" -o Acquire::Retries=2 -o Acquire::http::Timeout=30 \
            -o Acquire::https::Timeout=30 -o DPkg::Lock::Timeout=0 \
            -o APT::Get::AllowUnauthenticated=false -o Acquire::AllowInsecureRepositories=false \
            -o Acquire::AllowDowngradeToInsecureRepositories=false \
            -o Dpkg::Options::=--force-confold "${'$'}@" </dev/null
        }
        apt_failure() {
          if grep -Eiq 'could not get lock|unable to acquire.*lock|lock is held' "${'$'}log"; then
            printf 'APT_FAILURE:LOCK\n'
          elif grep -Eiq 'dpkg was interrupted' "${'$'}log"; then
            printf 'APT_FAILURE:DPKG_PENDING\n'
          elif grep -Eiq 'no space left|not enough free space' "${'$'}log"; then
            printf 'APT_FAILURE:SPACE\n'
          elif grep -Eiq 'unmet dependencies|held broken packages|problems, you have held' "${'$'}log"; then
            printf 'APT_FAILURE:DEPENDENCIES\n'
          elif grep -Eiq 'failed to fetch|could not resolve|timed out|hash sum mismatch' "${'$'}log"; then
            printf 'APT_FAILURE:DOWNLOAD\n'
          elif grep -Eiq 'dpkg: error|sub-process.*dpkg.*error' "${'$'}log"; then
            printf 'APT_FAILURE:DPKG\n'
          else
            printf 'APT_FAILURE:OTHER\n'
          fi
          exit "${'$'}1"
        }
        installed() {
          [ "$(dpkg-query -W -f='${'$'}{Status}' "${'$'}1" 2>/dev/null)" = 'install ok installed' ]
        }
        arch=$(dpkg --print-architecture) || exit 25
        wanted=' ${packages.joinToString(" ")}'
        case "${'$'}arch" in
          aarch64|x86_64) wanted="${'$'}wanted ollama" ;;
          *) printf 'ARCH_SKIP:ollama\n' ;;
        esac
        needs_install=0
        for pkg in ${'$'}wanted; do
          if [ "${'$'}pkg" = nodejs ] && installed nodejs-lts; then continue; fi
          if ! installed "${'$'}pkg"; then needs_install=1; break; fi
        done
        if [ "${'$'}needs_install" -eq 1 ] || [ '${if (maintenance) "1" else "0"}' -eq 1 ]; then
          apt_safe -o APT::Update::Error-Mode=any update >"${'$'}log" 2>&1 || apt_failure 21
          # Bootstrap can lag behind the rolling repository. Bring the package
          # baseline up first so curl/libcurl and other runtime pairs stay aligned.
          apt_safe --no-remove --with-new-pkgs -y upgrade >"${'$'}log" 2>&1 || apt_failure 22
        fi
        set --
        missing=0
        for pkg in ${'$'}wanted; do
          if [ "${'$'}pkg" = nodejs ] && installed nodejs-lts; then continue; fi
          if ! installed "${'$'}pkg"; then
            if apt-cache show "${'$'}pkg" >"${'$'}log" 2>&1; then
              set -- "${'$'}@" "${'$'}pkg"
            else
              printf 'UNAVAILABLE:%s\n' "${'$'}pkg"
              missing=1
            fi
          fi
        done
        if [ "${'$'}#" -gt 0 ]; then
          apt_safe --no-remove -y install "${'$'}@" >"${'$'}log" 2>&1 || apt_failure 23
        fi
        for pkg in ${'$'}wanted; do
          if [ "${'$'}pkg" = nodejs ] && installed nodejs-lts; then continue; fi
          if ! installed "${'$'}pkg"; then
            printf 'MISSING:%s\n' "${'$'}pkg"
            missing=1
          fi
        done
        [ "${'$'}missing" -eq 0 ] || exit 24
        apt_safe check >"${'$'}log" 2>&1 || exit 25
        probe() {
          if ! "${'$'}@" >"${'$'}log" 2>&1; then
            printf 'PROBE_FAILED:%s\n' "${'$'}1"
            exit 25
          fi
        }
        for cmd in git gh curl wget python node npm clang cmake make pkg-config rustc cargo magick sqlite3 rg jq shellcheck nano vim proot; do
          probe "${'$'}cmd" --version
        done
        probe ssh -V
        probe python -m pip --version
        probe java -version
        probe javac -version
        probe go version
        probe ffmpeg -version
        probe tmux -V
        case "${'$'}arch" in
          aarch64|x86_64) probe ollama --version ;;
        esac
        printf 'VERIFIED\n'
    """.trimIndent()
}
