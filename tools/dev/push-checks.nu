# What `jj push` refuses to push. Pure functions over what jj and Gradle report, so they're
# tested without a repository or a build (push-checks-test.nu).

# Problems with the commits about to be pushed: each a table row of change, empty, description.
export def stack-problems [commits: table]: nothing -> list<string> {
    $commits | each {|c|
        [
            (if $c.description == "" { $"($c.change) has no description" })
            (if $c.empty { $"($c.change) is empty" })
        ] | compact
    } | flatten
}

# Problems with a test run, from each result file's suite: a table row of tests, failures, errors.
export def test-run-problems [suites: table]: nothing -> list<string> {
    if ($suites | is-empty) { return ["no tests ran"] }
    let ran = $suites | get tests | math sum
    let failed = ($suites | get failures | math sum) + ($suites | get errors | math sum)
    if $ran == 0 { ["no tests ran"] } else if $failed > 0 { [$"($failed) of ($ran) tests failed"] } else { [] }
}

# Problems ktlint found, from its JSON report: a row per file of file and errors (line, message).
export def lint-problems [files: table]: nothing -> list<string> {
    $files | each {|f| $f.errors | each {|e| $"($f.file):($e.line): ($e.message)" } } | flatten
}

# Tests run in the working copy, so they cover what's pushed only when the working copy is empty and
# every bookmark being pushed points at its parent. [bookmarks] is a table row of name, at_parent.
export def working-copy-problems [bookmarks: table, --working-copy-has-changes]: nothing -> list<string> {
    let changes = if $working_copy_has_changes { ["the working copy has changes; `jj commit` them first"] } else { [] }
    let elsewhere = $bookmarks | where not at_parent | each {|b|
        $"($b.name) isn't at the working copy's parent, so the tests wouldn't cover it"
    }
    $changes ++ $elsewhere
}
