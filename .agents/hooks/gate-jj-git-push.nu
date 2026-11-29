# PreToolUse hook: require confirmation before raw `jj git push` so `jj push` is used instead.
# Exits 0 with no output on non-matching commands so normal permission checks apply.

def main [] {
    let raw = ($in | default "")
    let input = try { $raw | from json } catch { null }
    if not ($input | describe | str starts-with "record") { return }
    let cmd = ($input.toolCall?.args?.CommandLine? | default "")
    if ($cmd | is-empty) { return }

    let raw_jj_git_push = '(?m)(?:^|[;&|(])\s*(?:(?:/\S*/)?jj)\s+(?:(?:-[A-Za-z0-9]+(?:\s+\S+)?|--[A-Za-z0-9-]+(?:=\S+)?)\s+)*git\s+push(?:\s|$)'

    if ($cmd =~ $raw_jj_git_push) {
        {
            decision: "ask"
            reason: "Use `jj push` instead of raw `jj git push` so stack, ktlint, and JVM test checks run first."
        } | to json -r | print
    }
}
