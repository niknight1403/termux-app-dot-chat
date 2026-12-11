package com.nexusforge.ide

/** Fixed Termux packages only. No chat text, download URLs or plugin code enters this script. */
internal object DotToolMaintenance {
    private const val HOUR = 60 * 60 * 1000L
    const val MIN_FREE_BYTES = 3L * 1024 * 1024 * 1024
    val packages = listOf(
        "git", "gh", "curl", "wget", "openssh", "dnsutils", "python", "python-pip", "nodejs",
        "clang", "make", "cmake", "pkg-config", "openjdk-17", "rust", "golang",
        "ffmpeg", "imagemagick", "sqlite", "ripgrep", "jq", "findutils", "nano", "vim",
        "zip", "unzip", "tar", "rsync", "file", "tree", "bash", "shellcheck", "tmux", "proot-distro"
    )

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

    fun script(): String = """
        set -eu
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
        installed() {
          [ "$(dpkg-query -W -f='${'$'}{Status}' "${'$'}1" 2>/dev/null)" = 'install ok installed' ]
        }
        apt_safe -o APT::Update::Error-Mode=any update >"${'$'}log" 2>&1 || exit 21
        apt_safe --no-remove --with-new-pkgs -y upgrade >"${'$'}log" 2>&1 || exit 22
        set --
        missing=0
        for pkg in ${packages.joinToString(" ")}; do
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
          apt_safe --no-remove -y install "${'$'}@" >"${'$'}log" 2>&1 || exit 23
        fi
        for pkg in ${packages.joinToString(" ")}; do
          if [ "${'$'}pkg" = nodejs ] && installed nodejs-lts; then continue; fi
          if ! installed "${'$'}pkg"; then
            printf 'MISSING:%s\n' "${'$'}pkg"
            missing=1
          fi
        done
        [ "${'$'}missing" -eq 0 ] || exit 24
        apt_safe check >"${'$'}log" 2>&1 || exit 25
        git --version >"${'$'}log" 2>&1 && python --version >>"${'$'}log" 2>&1 &&
          node --version >>"${'$'}log" 2>&1 && ffmpeg -version >>"${'$'}log" 2>&1 &&
          magick -version >>"${'$'}log" 2>&1 || exit 25
        printf 'VERIFIED\n'
    """.trimIndent()
}
