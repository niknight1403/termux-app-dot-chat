package com.nexusforge.ide

/** Fixed, local-only diagnostics. Neither action modifies packages or downloads models. */
internal object DotOllamaTools {
    const val model = "qwen2.5:0.5b"
    private const val base = "http://127.0.0.1:11434"
    // -q must be first: ignore ~/.curlrc; no proxy, redirect or cloud fallback.
    private const val curl = "curl -q --noproxy '*' --proto '=http' --connect-timeout 3 --fail --silent --show-error"
    private fun command(script: String) = script.trimIndent().lineSequence().joinToString(" ") { it.trim() }

    val preflight = command("""
        (
        if [ -r /etc/os-release ] && [ -x /usr/bin/apt-get ]; then
          printf '%s\n' 'Linux-/Proot-Sitzung: mit exit in die normale Termux-Shell wechseln.' >&2; exit 20;
        fi;
        if [ "$(id -u)" = 0 ]; then
          printf '%s\n' 'Root-Sitzung: pkg erst in der normalen Termux-Shell verwenden.' >&2; exit 21;
        fi;
        if [ ! -x /data/data/com.termux/files/usr/bin/pkg ]; then
          printf '%s\n' 'Keine unterstützte native Termux-Umgebung erkannt.' >&2; exit 22;
        fi;
        arch=$(dpkg --print-architecture) || exit 23;
        case "${'$'}arch" in
          aarch64|x86_64) :;;
          *) printf 'Dieses Ollama-Paketprofil unterstützt aarch64 und x86_64 (erkannt: %s).\n' "${'$'}arch" >&2; exit 24;;
        esac;
        audit=$(dpkg --audit 2>&1) || { printf '%s\n' 'dpkg konnte nicht geprüft werden.' >&2; exit 25; };
        if [ -n "${'$'}audit" ]; then
          printf '%s\n' 'dpkg ist nicht sauber. In normaler Termux-Shell: dpkg --configure -a; danach erneut prüfen.' >&2; exit 26;
        fi;
        free_kb=$(df -Pk "${'$'}HOME" | awk 'END{ print $4 }');
        case "${'$'}free_kb" in ''|*[!0-9]*) printf '%s\n' 'Freier Speicher nicht verifizierbar.' >&2; exit 27;; esac;
        if [ "${'$'}free_kb" -lt 1048576 ]; then
          printf '%s\n' 'Weniger als 1 GiB frei: kein Modell herunterladen.' >&2; exit 28;
        fi;
        if ! command -v ollama >/dev/null 2>&1; then
          if apt-cache show ollama >/dev/null 2>&1 && apt-cache show ollama | grep -q '^Package: ollama$'; then
            printf '%s\n' 'Ollama fehlt. Paket im lokalen Index gefunden: pkg install ollama' >&2;
          else
            printf '%s\n' 'Ollama fehlt und wurde im Paketindex nicht gefunden. In Termux zuerst pkg update, dann erneut prüfen.' >&2;
          fi;
          exit 29;
        fi;
        printf 'Ollama vorhanden; %s KiB verfügbar. Modellprofil: %s. Kein Download ausgeführt.\n' "${'$'}free_kb" '$model';
        )
    """)

    val modelTest = command("""
        (
        set -o pipefail;
        command -v jq >/dev/null 2>&1 || { printf '%s\n' 'jq fehlt: in der normalen Termux-Shell pkg install jq ausführen.' >&2; exit 30; };
        tags=$($curl --max-time 8 --max-filesize 65536 '$base/api/tags') || {
          code=$?;
          if [ "${'$'}code" = 7 ]; then printf '%s\n' 'Kein lokaler Ollama-Dienst auf 127.0.0.1:11434 (curl 7).' >&2; fi;
          exit "${'$'}code";
        };
        printf '%s' "${'$'}tags" | jq -e 'any(.models[]?; .name == "$model")' >/dev/null ||
          { printf '%s\n' 'Kleines Testmodell fehlt. Einmal online: ollama pull $model' >&2; exit 31; };
        $curl --max-time 120 --max-filesize 65536 --no-buffer
          -H 'Content-Type: application/json' --data '{"model":"$model","prompt":"Antworte nur mit OK.","stream":true,"options":{"num_predict":16,"num_ctx":2048}}'
          '$base/api/generate' |
          jq --unbuffered -nre '
            foreach ((inputs | {part:.}), {eof:true}) as ${'$'}frame ({done:false, text:false};
              if ${'$'}frame.eof then
                if .done and .text then . else error("Ollama-Stream unvollständig oder leer") end
              elif .done or (${'$'}frame.part | type != "object") or ${'$'}frame.part.error or
                   (${'$'}frame.part.model != "$model") or (${'$'}frame.part.response | type != "string") or
                   (${'$'}frame.part.done | type != "boolean") then error("Ungültiger Ollama-Stream")
              else {done:${'$'}frame.part.done, text:(.text or (${'$'}frame.part.response | test("[^[:space:][:cntrl:]]")))} end;
              if ${'$'}frame.eof then "Ende des Antwortstreams."
              elif ${'$'}frame.part.response == "" then empty
              else "Ollama: " + (${'$'}frame.part.response | gsub("[[:cntrl:]]"; " ") | .[0:256]) end
            )' && printf '%s\n' 'Lokale Modellantwort vollständig.';
        )
    """)
}
