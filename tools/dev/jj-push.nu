# `jj push [bookmark...]` (a repo-level jj alias; see AGENTS.md): push only a described, non-empty
# stack whose JVM tests pass. With no bookmarks, pushes the ones at the working copy's parent.
# The decisions are in push-checks.nu; this only gathers what jj and Gradle report and acts on it.
use push-checks.nu *

def main [...bookmarks: string, --dry-run] {
    cd ($env.JJ_WORKSPACE_ROOT? | default (jj root))
    if ($env.JAVA_HOME? | is-empty) {
        refuse ["run `jj push` inside the dev shell (direnv), where Gradle finds its JDK"]
    }

    let names = if ($bookmarks | is-empty) {
        jj log -r '@-' --no-graph -T 'local_bookmarks.map(|b| b.name()).join("\n")' | lines | where $it != ""
    } else { $bookmarks }
    if ($names | is-empty) {
        refuse ["no bookmark at the working copy's parent; name the bookmarks to push"]
    }

    let parent = jj log -r '@-' --no-graph -T 'commit_id'
    let marks = $names | each {|name|
        {name: $name, at_parent: ((jj log -r $name --no-graph -T 'commit_id') == $parent)}
    }
    let working_copy_has_changes = (jj log -r '@' --no-graph -T 'if(empty, "", "changed")') != ""

    let outgoing = $"remote_bookmarks\(\)..\(($names | str join ' | ')\)"
    let commits = jj log -r $outgoing --no-graph -T 'change_id.short() ++ "\t" ++ empty ++ "\t" ++ description.first_line() ++ "\n"'
        | lines
        | split column "\t" change empty description
        | update empty {|c| $c.empty == "true" }

    let before_tests = (stack-problems $commits) ++ (working-copy-problems $marks --working-copy-has-changes=$working_copy_has_changes)
    if ($before_tests | is-not-empty) { refuse $before_tests }

    print "Checking for unused imports..."
    let report = mktemp -t ktlint.XXXXXX.json
    do { ktlint --reporter=$"json,output=($report)" "Learning/app/src/**/*.kt" "tools/gtfs-converter/src/**/*.kt" } | complete | ignore
    let lint = lint-problems (open --raw $report | from json)
    rm $report
    if ($lint | is-not-empty) { refuse ($lint ++ ["`ktlint --format` removes them"]) }

    print "Running the JVM tests on what's being pushed..."
    nu tools/dev/push-checks-test.nu
    do { cd Learning; ./gradlew testDebugUnitTest --rerun -q }
    let suites = glob Learning/app/build/test-results/testDebugUnitTest/*.xml
        | each {|file| open $file | get attributes }
        | each {|suite| {tests: ($suite.tests | into int), failures: ($suite.failures | into int), errors: ($suite.errors | into int)} }
    let after_tests = test-run-problems $suites
    if ($after_tests | is-not-empty) { refuse $after_tests }
    print $"Tests: ($suites | get tests | math sum) passed"

    let push_args = $names | each {|name| [--bookmark $name] } | flatten
    if $dry_run { jj git push ...$push_args --dry-run } else { jj git push ...$push_args }
}

def refuse [problems: list<string>] {
    print "jj push refused:"
    $problems | each {|p| print $"  - ($p)" }
    exit 1
}
