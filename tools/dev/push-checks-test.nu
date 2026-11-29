# Run with: nu tools/dev/push-checks-test.nu
use std/assert
use push-checks.nu *

def commit [change: string, --empty, --description: string = "Do a thing."] {
    {change: $change, empty: $empty, description: $description}
}

def main [] {
    let tests = [
        {
            name: "a stack of described commits with changes has no problems"
            run: {|| assert equal (stack-problems [(commit abc)]) [] }
        }
        {
            name: "an undescribed commit can't be pushed"
            run: {|| assert equal (stack-problems [(commit abc) (commit def --description "")]) ["def has no description"] }
        }
        {
            name: "an empty commit can't be pushed"
            run: {|| assert equal (stack-problems [(commit abc --empty)]) ["abc is empty"] }
        }
        {
            # Gradle skips an up-to-date test task and runs nothing; that mustn't read as a pass.
            name: "a run in which no tests ran is refused"
            run: {|| assert equal (test-run-problems []) ["no tests ran"] }
        }
        {
            name: "a run with failing tests is refused"
            run: {||
                let suites = [[tests failures errors]; [5 1 0] [3 0 1]]
                assert equal (test-run-problems $suites) ["2 of 8 tests failed"]
            }
        }
        {
            name: "a run in which every test passed is accepted"
            run: {|| assert equal (test-run-problems [[tests failures errors]; [5 0 0] [3 0 0]]) [] }
        }
        {
            # The tests would run on the working copy's changes, which aren't being pushed.
            name: "a working copy with changes is refused"
            run: {||
                let bookmarks = [[name at_parent]; [main true]]
                assert equal (working-copy-problems $bookmarks --working-copy-has-changes) ["the working copy has changes; `jj commit` them first"]
            }
        }
        {
            name: "a bookmark not at the working copy's parent is refused, since the tests don't cover it"
            run: {||
                let bookmarks = [[name at_parent]; [main true] [old-branch false]]
                assert equal (working-copy-problems $bookmarks) ["old-branch isn't at the working copy's parent, so the tests wouldn't cover it"]
            }
        }
        {
            name: "a lint run that found nothing has no problems"
            run: {|| assert equal (lint-problems [{file: "app/B.kt", errors: []}]) [] }
        }
        {
            name: "an unused import is refused, by file and line"
            run: {||
                let files = [{file: "app/B.kt", errors: [{line: 5, column: 1, message: "Unused import", rule: "standard:no-unused-imports"}]}]
                assert equal (lint-problems $files) ["app/B.kt:5: Unused import"]
            }
        }
    ]
    let failed = $tests | each {|test|
        try { do $test.run; print $"ok    ($test.name)"; null } catch {|e| print $"FAIL  ($test.name)\n      ($e.msg)"; $test.name }
    } | compact
    print $"Tests: ($tests | length), failed ($failed | length)"
    if ($failed | is-not-empty) { exit 1 }
}
