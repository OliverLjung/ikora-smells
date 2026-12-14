#!/usr/bin/env python3
"""Budget stress generator (round 19). Stdlib only, seeded, deterministic.

Builds synthetic Robot Framework suites that reproduce the MEASURED cost profile of the heavy real commits, not their
shapes or names. Only numbers are used (see "Budget stress generator" in README.md). All names are neutral
(Suite A, Helper One Alpha, ${value}, item_NN_J).

Generated shape (all sizes are parameters):
  * a helper chain `depth` levels deep with a diamond call graph: every level has `fanout` keyword variants and
    every variant calls two variants of the next level, so all paths meet again; the bottom level calls ONE shared leaf
    keyword (3 sequential loops, many library calls). Each level loops over a literal list (`iterations` items) and, per
    loop body, makes `calls` calls (share `unknown_share` of them library keywords of unknown effect called by literal
    name) and `state_updates` state updates (Set Suite/Test Variable, list and dictionary updates) and the calls into the
    next level inside an IF/ELSE.
  * `contexts` distinct caller keywords spread over `ctx_files` resource files; `suites` suites with `tests` tests
    in total; every helper file is padded with unused keywords up to `resource_lines` lines.
  * test kinds: literal tail (known literal calls after the helper), probe (a run-time name that is only known when the
    helper's state updates were analysed to the end), static defects (one misspelled keyword, one keyword whose
    resource is not imported by that suite). The first and the last test are the same probe in the same context.

For every set three fixtures are written (same helper code): `<base>` (all tests), `<base>_half` (the first quarter of the
tests: fewer callers), `<base>_rev` (same tests, order reversed within each suite).

Usage:
  python gen_budget_stress.py --profile light|medium|heavy|all [--seed S] --out DIR [parameter overrides]
  python gen_budget_stress.py --evaluate CHECKER_OUTPUT.txt --spec DIR/budget_stress_spec.json
DIR is a checker root: `java -cp <jar> CheckFixtures.java DIR` (run from DIR/fixtures). `sh run.sh <jar> [python]
--stress-budget PROFILE [--seed S]` does generate + check + evaluate. The same (profile, seed, overrides) always gives
byte-identical files. Seeds that are not committed can be used as a hidden-set check.
"""
import argparse
import json
import math
import os
import random
import re
import sys

POOL_LIMIT = 100000   # measured replay pool of the real heavy runs (unknown effects + import replay)
UNIT_COST = 16        # measured charge of one call of unknown effect (a plain statement costs 1)

LEVEL_WORDS = ["One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight"]
VARIANTS = ["Alpha", "Beta", "Gamma", "Delta", "Epsilon"]
LEAF = "Helper Leaf Alpha"
COLD = "Helper Cold Alpha"

# Numbers come from the measured heavy profile (r19_constructs.md section 5): depth to the consumer 6 keyword levels,
# helper with 11 calls and 3 sequential loops, 1-4 calls per loop body, about 100 % calls of unknown effect, 250-350
# tests per commit, 50 for light, one resource of about 5000 lines, mutable caller state 3 per helper.
PROFILES = {
    # light (round 19 calibration, needs another calibration run): same expensive helper chain as heavy, but only
    # 1 of 11 caller contexts (hot_share 0.09, about 9 %) reaches it; the others call a cheap helper.
    "light": dict(depth=4, fanout=2, iterations=4, calls=2, unknown_share=0.95, leaf_calls=11, leaf_loops=3,
                  leaf_loop_calls=1, state_updates=3, tests=50, contexts=11, suites=2, ctx_files=2,
                  resource_lines=80, static_tests=2, probe_share=0.5, max_share=0.0, seed=101,
                  hot_share=0.09, ctx_prefix=10, mutable_reads=1),
    "medium": dict(depth=3, fanout=2, iterations=4, calls=3, unknown_share=0.8, leaf_calls=8, leaf_loops=2,
                   leaf_loop_calls=2, state_updates=3, tests=150, contexts=6, suites=3, ctx_files=3,
                   resource_lines=1000, static_tests=4, probe_share=0.5, max_share=0.02, seed=202,
                   hot_share=1.0, ctx_prefix=0, mutable_reads=0),
    # heavy: iterations 4, depth 4, fan-out 2 -> each leaf statement is entered 4*2*4*2*4*2*4 = 2048 times per test
    # (measured: one statement charged 1,800-1,950 times); leaf of 11 unknown-effect calls in 3 sequential loops.
    "heavy": dict(depth=4, fanout=2, iterations=4, calls=2, unknown_share=0.95, leaf_calls=11, leaf_loops=3,
                  leaf_loop_calls=1, state_updates=3, tests=300, contexts=10, suites=4, ctx_files=4,
                  resource_lines=5000, static_tests=6, probe_share=0.5, max_share=0.05, seed=303,
                  # round 19 calibration (needs another calibration run): 8 of 10 contexts hot (about 80 %),
                  # ctx_prefix 10 gives ~10 distinct depletion sites, mutable_reads 1 reads the caller's suite variable.
                  hot_share=0.8, ctx_prefix=10, mutable_reads=1),
    # closure family (round 19d): the cost is DIFFUSE, not one deep helper. Many resource files (imported transitively
    # as a binary tree from closure_000), each with `kws_per_resource` keywords of `unknown_calls` calls of unknown
    # effect (Run Keyword And Ignore Error around library keywords); every caller context calls the entry keyword of
    # `touch` resources. Demand per test = touch * kws_per_resource * unknown_calls * 16 units against the pool of
    # 100,000 (about 6,250 such calls). Light: 20 x 10 x 10 = 2,000 calls = 32,000 units (0.32 x pool).
    # Heavy: 40 x 10 x 20 = 8,000 calls = 128,000 units (1.28 x pool, above it by design).
    "closure_light": dict(family="closure", resources=20, kws_per_resource=10, unknown_calls=10, touch=20,
                          depth=1, fanout=1, iterations=1, calls=0, unknown_share=1.0, leaf_calls=0, leaf_loops=0,
                          leaf_loop_calls=0, state_updates=0, tests=30, contexts=4, suites=2, ctx_files=2,
                          resource_lines=0, static_tests=2, probe_share=0.5, max_share=0.0, seed=505,
                          hot_share=1.0, ctx_prefix=0, mutable_reads=0),
    "closure_heavy": dict(family="closure", resources=40, kws_per_resource=10, unknown_calls=20, touch=40,
                          depth=1, fanout=1, iterations=1, calls=0, unknown_share=1.0, leaf_calls=0, leaf_loops=0,
                          leaf_loop_calls=0, state_updates=0, tests=60, contexts=6, suites=3, ctx_files=2,
                          resource_lines=0, static_tests=4, probe_share=0.5, max_share=0.05, seed=404,
                          hot_share=1.0, ctx_prefix=0, mutable_reads=0),
}
INT_KEYS = ["depth", "fanout", "iterations", "calls", "leaf_calls", "leaf_loops", "leaf_loop_calls", "state_updates",
            "tests", "contexts", "suites", "ctx_files", "resource_lines", "static_tests", "ctx_prefix",
            "mutable_reads", "resources", "kws_per_resource", "unknown_calls", "touch"]
FLOAT_KEYS = ["unknown_share", "probe_share", "max_share", "hot_share"]

# <R> result variable name, <N> number, <ITEM> loop variable (or the argument outside loops).
UNKNOWN_CALLS = [
    "${<R>}=    OperatingSystem.Get Environment Variable    ${<ITEM>}    fallback",
    "${<R>}=    OperatingSystem.List Directory    ${<ITEM>}",
    "${<R>}=    Evaluate    len(str($<ITEM>))",
    "Append To List    ${acc}    ${<ITEM>}",
    "Remove Values From List    ${acc}    ${<ITEM>}",
    "Set To Dictionary    ${map}    ${<ITEM>}=${value}",
    "${<R>}=    Collections.Get Dictionary Values    ${map}",
    "${<R>}=    Collections.Get Dictionary Keys    ${map}",
]
KNOWN_CALLS = [
    "Log    ${<ITEM>}",
    "${<R>}=    Set Variable    literal_<N>",
    "Should Be Equal    ${<ITEM>}    ${<ITEM>}",
    "${<R>}=    Get Length    ${acc}",
]
STATE_UPDATES = [
    "Set Suite Variable    ${STATE_<L>}    ${<ITEM>}",
    "Append To List    ${SHARED_LIST}    ${<ITEM>}",
    "Set To Dictionary    ${SHARED_MAP}    ${<ITEM>}=${value}",
    "Set Test Variable    ${LAST_<L>}    ${<ITEM>}",
]


def check_params(p):
    if not 1 <= p["depth"] <= len(LEVEL_WORDS):
        raise SystemExit("depth must be 1..%d" % len(LEVEL_WORDS))
    if not 1 <= p["fanout"] <= len(VARIANTS):
        raise SystemExit("fanout must be 1..%d" % len(VARIANTS))
    for key, low in (("iterations", 1), ("calls", 0), ("leaf_calls", 0), ("leaf_loops", 0), ("leaf_loop_calls", 0),
                     ("state_updates", 0), ("tests", 8), ("contexts", 1), ("suites", 2), ("ctx_files", 1),
                     ("resource_lines", 0), ("static_tests", 2)):
        if key == "suites" and p[key] > 8:
            raise SystemExit("suites must be at most 8")
        if p[key] < low:
            raise SystemExit("%s must be >= %d" % (key, low))
    if p["static_tests"] > p["tests"] // 2:
        raise SystemExit("static_tests must be at most tests / 2")
    for key in ("ctx_prefix", "mutable_reads"):
        if p[key] < 0:
            raise SystemExit("%s must be >= 0" % key)
    if p.get("family") == "closure":
        for key in ("resources", "kws_per_resource", "unknown_calls", "touch"):
            if p[key] < 1:
                raise SystemExit("%s must be >= 1" % key)
        if p["touch"] > p["resources"]:
            raise SystemExit("touch must be at most resources")
    for key in ("unknown_share", "probe_share", "max_share", "hot_share"):
        if not 0.0 <= p[key] <= 1.0:
            raise SystemExit("%s must be 0..1" % key)


def make_calls(rng, count, share, counter, indent, item):
    lines = []
    for _ in range(count):
        counter[0] += 1
        template = rng.choice(UNKNOWN_CALLS) if rng.random() < share else rng.choice(KNOWN_CALLS)
        text = template.replace("<R>", "r%d" % counter[0]).replace("<N>", str(counter[0])).replace("<ITEM>", item)
        lines.append(indent + text)
    return lines


def mutable_lines(count, counter, indent, item):
    """Unknown-effect calls whose argument is built from the caller's mutable suite variable ${CTX_TAG}."""
    lines = []
    for _ in range(count):
        counter[0] += 1
        lines.append(indent + "${r%d}=    OperatingSystem.Get Environment Variable    ${CTX_TAG}_${%s}    fallback"
                     % (counter[0], item))
    return lines


def state_lines(count, label, indent, item):
    return [indent + STATE_UPDATES[n % len(STATE_UPDATES)].replace("<L>", label).replace("<ITEM>", item)
            for n in range(count)]


def kw_name(level, variant):
    return "Helper %s %s" % (LEVEL_WORDS[level - 1], VARIANTS[variant])


def next_targets(p, variant):
    if p["fanout"] == 1:
        return [0]
    return [variant % p["fanout"], (variant + 1) % p["fanout"]]


def literal_list(rng, count):
    return ["item_%02d_%d" % (rng.randint(10, 99), j) for j in range(count)]


def level_keyword(rng, p, level, variant, counter):
    items = "    ".join(literal_list(rng, p["iterations"]))
    lines = [kw_name(level, variant), "    [Arguments]    ${value}", "    ${acc}=    Create List",
             "    ${map}=    Create Dictionary", "    FOR    ${item}    IN    " + items]
    lines += make_calls(rng, p["calls"], p["unknown_share"], counter, "        ", "item")
    lines += mutable_lines(p["mutable_reads"], counter, "        ", "item")
    lines += state_lines(p["state_updates"], "L%d" % level, "        ", "item")
    if level < p["depth"]:
        lines.append("        IF    '${item}' != 'skip_me'")
        for target in next_targets(p, variant):
            lines.append("            %s    ${item}" % kw_name(level + 1, target))
        lines += ["        ELSE", "            Log    skipped", "        END"]
    else:
        lines.append("        %s    ${item}" % LEAF)
    lines.append("    END")
    if level == 1:
        # The probe: only known when the analysis reached the end of the helper.
        lines.append("    Set Test Variable    ${PROBE_KW}    Log")
    return lines


def leaf_keyword(rng, p, counter):
    lines = [LEAF, "    [Arguments]    ${value}", "    ${acc}=    Create List", "    ${map}=    Create Dictionary"]
    straight = max(0, p["leaf_calls"] - p["leaf_loops"] * p["leaf_loop_calls"])
    lines += make_calls(rng, straight, p["unknown_share"], counter, "    ", "value")
    for _ in range(p["leaf_loops"]):
        lines.append("    FOR    ${item}    IN    " + "    ".join(literal_list(rng, p["iterations"])))
        lines += make_calls(rng, p["leaf_loop_calls"], p["unknown_share"], counter, "        ", "item")
        lines += mutable_lines(p["mutable_reads"], counter, "        ", "item")
        lines += state_lines(p["state_updates"], "LEAF", "        ", "item")
        lines.append("    END")
    lines.append("    Set Suite Variable    ${LEAF_DONE}    ${value}")
    return lines


def filler(line_budget, tag):
    lines = []
    n = 0
    while len(lines) + 5 <= line_budget:
        n += 1
        lines += ["Unused Filler %s %04d" % (tag, n), "    [Arguments]    ${text}", "    Log    ${text}",
                  "    RETURN    ${text}", ""]
    return lines


def resource_text(libs, resources, blocks, pad_lines, tag, doc):
    lines = ["*** Settings ***", "Documentation    " + doc]
    lines += ["Library          " + lib for lib in libs]
    lines += ["Resource         " + res for res in resources]
    lines += ["", "*** Keywords ***"]
    lines += filler(pad_lines, tag)
    for block in blocks:
        lines += block + [""]
    return "\n".join(lines) + "\n"


def is_hot(c, p):
    """Contexts below hot_count reach the expensive helper chain; the others call the cheap helper."""
    if p["hot_share"] <= 0:
        return False
    return c < max(1, int(round(p["hot_share"] * p["contexts"])))


CLOSURE_UNKNOWN = [
    "Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback",
    "Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}",
    "Run Keyword And Ignore Error    Evaluate    len(str($value))",
]


def closure_resource(rng, p, i):
    """Resource i of the closure: an entry keyword, `kws_per_resource` steps with `unknown_calls` unknown-effect calls."""
    n = p["resources"]
    children = [j for j in (2 * i + 1, 2 * i + 2) if j < n]
    entry = ["Closure Entry %03d" % i, "    [Arguments]    ${value}"]
    entry += ["    Closure Step %03d %02d    ${value}" % (i, k) for k in range(p["kws_per_resource"])]
    blocks = [entry]
    for k in range(p["kws_per_resource"]):
        step = ["Closure Step %03d %02d" % (i, k), "    [Arguments]    ${value}"]
        step += ["    " + rng.choice(CLOSURE_UNKNOWN) for _ in range(p["unknown_calls"])]
        blocks.append(step)
    return resource_text(["Collections", "OperatingSystem"],
                         ["common.resource"] + ["closure_%03d.resource" % j for j in children],
                         blocks, 0, "K%03d" % i, "Closure resource %d of a synthetic budget stress set." % i)


def closure_context_keyword(c, p):
    start = (c * 7) % p["resources"]
    lines = ["Caller Context %02d" % c, "    [Arguments]    ${tag}"]
    for k in range(p["touch"]):
        lines.append("    Closure Entry %03d    ${tag}" % ((start + k) % p["resources"]))
    lines.append("    Set Test Variable    ${PROBE_KW}    Log")
    return lines


def context_keyword(c, ctx_id, p):
    if p.get("family") == "closure":
        return closure_context_keyword(c, p)
    lines = ["Caller Context %02d" % c, "    [Arguments]    ${tag}",
             "    Set Suite Variable    ${CTX_TAG}    ${tag}",
             "    Set To Dictionary    ${SHARED_MAP}    ctx_%02d=${tag}" % c]
    if not is_hot(c, p):
        return lines + ["    %s    ${tag}" % COLD]
    # c % ctx_prefix extra unknown-effect calls shift where the replay pool runs dry (distinct depletion sites)
    if p["ctx_prefix"] > 0:
        for n in range(c % p["ctx_prefix"]):
            lines.append("    ${pre_%d_%d}=    OperatingSystem.Get Environment Variable    ${tag}    fallback" % (c, n))
    return lines + ["    %s    ${tag}" % kw_name(1, 0)]


def estimate_charges(p):
    """Naive demand in unknown-effect charges per entry of the first helper (no caching, no exhaustion)."""
    if p.get("family") == "closure":
        return float(p["touch"] * p["kws_per_resource"] * p["unknown_calls"]), 1.0
    share = p["unknown_share"]
    leaf = (max(0, p["leaf_calls"] - p["leaf_loops"] * p["leaf_loop_calls"]) * share
            + p["leaf_loops"] * p["iterations"] * p["leaf_loop_calls"] * share)
    cost = leaf
    entries_leaf = 1.0
    for level in range(p["depth"], 0, -1):
        nxt = 1 if level == p["depth"] else (2 if p["fanout"] > 1 else 1)
        cost = p["iterations"] * (p["calls"] * share + nxt * cost)
        if level < p["depth"]:
            entries_leaf *= p["iterations"] * nxt
    entries_leaf *= p["iterations"]
    return cost, entries_leaf


def build_tests(rng, p):
    """Ordered list of dicts (name, kind, ctx, suite). First and last are the same probe in context 0."""
    total = p["tests"]
    kinds = ["literal"] * total
    probes = max(2, min(int(round(total * p["probe_share"])), total - p["static_tests"]))
    for i in range(probes):
        kinds[i] = "probe"
    for i in range(p["static_tests"]):
        kinds[probes + i] = "static_spelling" if i % 2 == 0 else "static_import"
    # the first and the last slot are probes: take two probes out of the pool before shuffling
    pool = list(kinds)
    pool.remove("probe")
    pool.remove("probe")
    rng.shuffle(pool)
    kinds = ["probe"] + pool + ["probe"]
    contexts = [j % p["contexts"] for j in range(total)]
    rng.shuffle(contexts)
    contexts[0] = 0
    contexts[-1] = 0
    tests = []
    for i, kind in enumerate(kinds):
        suite = i % p["suites"]
        if kind == "static_import":
            suite = 1 + (i % (p["suites"] - 1))   # suite A is the only one importing the extra resource
        label = {"literal": "Literal Tail", "probe": "Probe", "static_spelling": "Misspelled",
                 "static_import": "Missing Import"}[kind]
        tests.append(dict(name="T%04d %s C%02d" % (i + 1, label, contexts[i]), kind=kind, ctx=contexts[i],
                          suite=suite))
    return tests


def test_body(t):
    lines = ["    Caller Context %02d    run_%02d" % (t["ctx"], t["ctx"])]
    if t["kind"] == "literal":
        lines += ["    Log    done", "    Should Be Equal    a    a", "    ${pair}=    Create List    a    b"]
    elif t["kind"] == "probe":
        lines += ["    Run Keyword    ${PROBE_KW}    probe"]
    elif t["kind"] == "static_spelling":
        lines += ["    Lgo    done"]
    else:
        lines += ["    Isolated Extra Keyword"]
    return lines


def suite_text(index, tests, with_extra, ctx_files):
    letter = "ABCDEFGH"[index]
    lines = ["*** Settings ***", "Documentation    Suite %s of a synthetic budget stress set." % letter,
             "Library          Collections"]
    lines += ["Resource         ctx_%d.resource" % (i + 1) for i in range(ctx_files)]
    if with_extra:
        lines.append("Resource         extra.resource")
    lines += ["", "*** Test Cases ***"]
    for t in tests:
        lines.append(t["name"])
        lines += test_body(t)
        lines.append("")
    return "\n".join(lines) + "\n"


def expectation(t, p):
    kind = t["kind"]
    if kind == "literal":
        return {"role": "fix", "now": None, "unresolved": 0,
                "cause": "round 19 budget stress: known literal calls after the shared helper must resolve at the default budget (0 %)"}
    if kind == "probe":
        entry = {"role": "fix", "now": None}
        if p["max_share"] > 0:
            entry["accept"] = [{"unresolved": 0}, {"unresolved": 1}]
            entry["cause"] = ("round 19 budget stress: state-derived name after the helper; 0 expected, 1 tolerated only "
                              "inside the share limit %.0f %% checked by gen_budget_stress.py --evaluate" % (p["max_share"] * 100))
        else:
            entry["unresolved"] = 0
            entry["cause"] = "round 19 budget stress (light): state-derived name after the helper must resolve"
        return entry
    reason = "misspelled keyword" if kind == "static_spelling" else "keyword whose resource is not imported by this suite"
    return {"role": "guard", "now": None, "unresolved": 1, "reasons": ["keyword_not_found"],
            "cause": "round 19 budget stress: static defect (%s) in a heavy-cost test must still be reported" % reason}


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(text)


def generate_set(profile, seed, overrides, out_dir):
    p = dict(PROFILES[profile])
    p.update({k: v for k, v in overrides.items() if v is not None})
    if seed is not None:
        p["seed"] = seed
    check_params(p)
    rng = random.Random("%s:%d" % (profile, p["seed"]))
    counter = [0]
    base = "gen_budget_%s_s%d" % (profile, p["seed"])

    # shared files (identical in the three fixtures of the set)
    files = {}
    files["common.resource"] = (
        "*** Settings ***\nDocumentation    Shared variables of a synthetic budget stress set.\n\n*** Variables ***\n"
        "@{SHARED_LIST}    seed_a    seed_b\n&{SHARED_MAP}     key_a=value_a\n")
    files["extra.resource"] = ("*** Settings ***\nDocumentation    Keyword defined outside the import closure of most suites.\n\n"
                               "*** Keywords ***\nIsolated Extra Keyword\n    Log    extra\n")
    pad = p["resource_lines"]
    closure = p.get("family") == "closure"
    if closure:
        for i in range(p["resources"]):
            files["closure_%03d.resource" % i] = closure_resource(rng, p, i)
    root = "closure_000.resource" if closure else "helpers_l1.resource"
    for level in range(1, (0 if closure else p["depth"]) + 1):
        variants = [0] if level == 1 else list(range(p["fanout"]))
        blocks = [level_keyword(rng, p, level, v, counter) for v in variants]
        if level == 1:
            # cheap helper for cold contexts: same probe, same depth, no expensive chain
            blocks.append([COLD, "    [Arguments]    ${value}", "    Log    ${value}",
                           "    Set Test Variable    ${PROBE_KW}    Log"])
        if level == p["depth"]:
            blocks.append(leaf_keyword(rng, p, counter))
        resources = ["common.resource"]
        if level < p["depth"]:
            resources.append("helpers_l%d.resource" % (level + 1))
        files["helpers_l%d.resource" % level] = resource_text(
            ["Collections", "OperatingSystem"], resources, blocks, pad, "L%d" % level,
            "Helper level %d of a synthetic budget stress set." % level)
    for f in range(p["ctx_files"]):
        blocks = [context_keyword(c, f, p) for c in range(p["contexts"]) if c % p["ctx_files"] == f]
        files["ctx_%d.resource" % (f + 1)] = resource_text(
            ["Collections"], ["common.resource", root], blocks, max(0, pad // 4), "C%d" % (f + 1),
            "Caller contexts of a synthetic budget stress set.")

    tests = build_tests(rng, p)
    half = tests[:max(2, p["tests"] // 4)]

    def fixture_files(selection, reverse):
        out = dict(files)
        for s in range(p["suites"]):
            chosen = [t for t in selection if t["suite"] == s]
            if reverse:
                chosen = list(reversed(chosen))
            if chosen:
                out["suite_%s.robot" % "abcdefgh"[s]] = suite_text(s, chosen, s == 0, p["ctx_files"])
        return out

    fixtures = [(base, tests, False, "main"), (base + "_half", half, False, "half"), (base + "_rev", tests, True, "rev")]
    expected = {}
    for name, selection, reverse, _label in fixtures:
        for fname, text in fixture_files(selection, reverse).items():
            write(os.path.join(out_dir, "fixtures", name, fname), text)
        expected[name] = {t["name"]: expectation(t, p) for t in (list(reversed(selection)) if reverse else selection)}

    charges, entries = estimate_charges(p)
    spec = dict(name=base, profile=profile, seed=p["seed"], params=p, max_share=p["max_share"],
                fixtures={"main": base, "half": base + "_half", "rev": base + "_rev"},
                tests={t["name"]: t["kind"] for t in tests}, first=tests[0]["name"], last=tests[-1]["name"],
                half_tests=[t["name"] for t in half],
                estimated_unknown_charges_per_entry=round(charges, 1),
                estimated_units_per_entry=round(charges * UNIT_COST, 1),
                estimated_leaf_statement_entries=round(entries, 1))
    return base, expected, spec


def describe(spec):
    p = spec["params"]
    counts = {}
    for kind in spec["tests"].values():
        counts[kind] = counts.get(kind, 0) + 1
    lines = [
        "## %s (profile %s, seed %d)" % (spec["name"], spec["profile"], spec["seed"]), "",
        "Parameters: " + ", ".join("%s=%s" % (k, p[k]) for k in sorted(p)), "",
        "Tests: %d (%s); contexts %d; suites %d; helper depth %d, fan-out %d (diamond); the first and the last test are "
        "the same probe in context 0." % (p["tests"], ", ".join("%s %d" % kv for kv in sorted(counts.items())),
                                          p["contexts"], p["suites"], p["depth"], p["fanout"]), "",
        "Naive demand per entry of the first helper, without caching and without any limit (estimate, not measured): "
        "%.0f unknown-effect charges, about %.0f units against a replay pool of %d (%.1f x); the leaf statements are "
        "entered about %.0f times." % (spec["estimated_unknown_charges_per_entry"],
                                      spec["estimated_units_per_entry"], POOL_LIMIT,
                                      spec["estimated_units_per_entry"] / POOL_LIMIT,
                                      spec["estimated_leaf_statement_entries"]), "",
        "Acceptance (workload independent; no limit may depend on the number of tests, their order or the files):", "",
        "1. Literal tests (known literal calls after the helper): 0 unresolved calls, 0 % of these tests exhausted, at the "
        "DEFAULT budget (no BUDGET override).",
        "2. Share of non-static tests with any unresolved call (exhausted): at most %.0f %% (light: none; medium 2 %%; "
        "heavy 5 %%)." % (spec["max_share"] * 100),
        "3. Order independence: the first and the last test (same body) have the same result, in `%s` and in `%s`; "
        "the share in `%s` differs from the main set by at most 1 point and at most 1 + 1 %% of the tests change "
        "status." % (spec["fixtures"]["main"], spec["fixtures"]["rev"], spec["fixtures"]["rev"]),
        "4. Independence of the number of callers: every test of `%s` (a quarter of the tests, the same helpers) has at "
        "least as many unresolved calls as the same test in `%s`; adding callers must not raise the per-test cost "
        "(summaries of analysed or exhausted helpers are reused)." % (spec["fixtures"]["half"], spec["fixtures"]["main"]),
        "5. Static defects (misspelled keyword, keyword outside the import closure) in these heavy tests: exactly 1 "
        "record each, reason keyword_not_found, never hidden by exhaustion and never turned into an exhaustion record.",
        "6. Hidden set: run the same command with a seed that is not committed (`--seed S`); the criteria are the same "
        "and no fixture name or test name is part of any rule.", ""]
    return "\n".join(lines)


def generate(profiles, seed, overrides, out_dir):
    fixtures, specs, parts = {}, [], []
    for profile in profiles:
        base, expected, spec = generate_set(profile, seed, overrides, out_dir)
        fixtures.update(expected)
        specs.append(spec)
        parts.append(describe(spec))
    doc = ("Generated by gen_budget_stress.py (round 19). Roles: fix = must resolve; guard = static defect must stay "
           "reported. now = null (not measured). The share, order and caller-count criteria are checked by "
           "`gen_budget_stress.py --evaluate`, see expected_results.md.")
    write(os.path.join(out_dir, "expected.json"), json.dumps({"_doc": doc, "fixtures": fixtures}, indent=2) + "\n")
    write(os.path.join(out_dir, "budget_stress_spec.json"), json.dumps({"sets": specs}, indent=2) + "\n")
    write(os.path.join(out_dir, "expected_results.md"), "# Budget stress: expected results\n\n" + "\n".join(parts))
    return specs


LINE = re.compile(r"^\s+(PASS|FAIL)\s+(\S+)\s+(.*?)\s+(unresolved=(\d+)\b.*|TEST NOT FOUND.*|CRASH.*)$")


def parse_checker(path):
    results, fixture = {}, None
    with open(path, encoding="utf-8", errors="replace") as handle:
        for raw in handle:
            line = raw.rstrip("\n")
            if line.startswith("##### "):
                fixture = line[6:].strip()
                results[fixture] = {}
                continue
            match = LINE.match(line)
            if fixture and match:
                count = int(match.group(5)) if match.group(5) is not None else None
                results[fixture][match.group(3)] = (count, match.group(4))
    return results


def evaluate(output_path, spec_path):
    with open(spec_path, encoding="utf-8") as handle:
        sets = json.load(handle)["sets"]
    results = parse_checker(output_path)
    failures = []

    def bad(kind, count, text):
        if kind in ("literal", "probe"):
            return count is None or count > 0
        return count != 1 or "keyword_not_found" not in text

    for s in sets:
        kinds, share_of = s["tests"], {}
        for label in ("main", "half", "rev"):
            fx = s["fixtures"][label]
            res = results.get(fx)
            if res is None:
                failures.append("%s: fixture missing from the checker output" % fx)
                continue
            dynamic = [n for n in res if kinds.get(n, "").split("_")[0] in ("literal", "probe")]
            flagged = [n for n in dynamic if bad(kinds[n], *res[n])]
            share_of[label] = (len(flagged) / len(dynamic)) if dynamic else 0.0
            literal = [n for n in flagged if kinds[n] == "literal"]
            static = [n for n in res if kinds.get(n, "").startswith("static") and bad(kinds[n], *res[n])]
            print("%s: tests %d, exhausted %d (%.1f %%, limit %.1f %%), literal exhausted %d, static defects lost %d"
                  % (fx, len(res), len(flagged), share_of[label] * 100, s["max_share"] * 100, len(literal), len(static)))
            if share_of[label] > s["max_share"] + 1e-9:
                failures.append("%s: exhausted share %.1f %% above %.1f %%" % (fx, share_of[label] * 100, s["max_share"] * 100))
            if literal:
                failures.append("%s: %d literal test(s) exhausted, e.g. %s" % (fx, len(literal), literal[0]))
            if static:
                failures.append("%s: %d static defect(s) not reported once as keyword_not_found, e.g. %s" % (fx, len(static), static[0]))
        main, half, rev = (results.get(s["fixtures"][k]) for k in ("main", "half", "rev"))
        if main and rev:
            absent = (None, "")
            if (main.get(s["first"], absent)[0] != main.get(s["last"], absent)[0]
                    or rev.get(s["first"], absent)[0] != rev.get(s["last"], absent)[0]):
                failures.append("%s: first and last test (same body) differ in result" % s["name"])
            flips = sum(1 for n in main if n in rev and (kinds.get(n, "").split("_")[0] in ("literal", "probe"))
                        and bad(kinds[n], *main[n]) != bad(kinds[n], *rev[n]))
            allowed = 1 + int(0.01 * len(main))
            print("%s: order flips main vs reversed: %d (allowed %d)" % (s["name"], flips, allowed))
            if flips > allowed:
                failures.append("%s: %d tests change status when the order is reversed" % (s["name"], flips))
            if abs(share_of["main"] - share_of["rev"]) > 0.01 + 1e-9:
                failures.append("%s: share depends on order (%.1f %% vs %.1f %%)" % (s["name"], share_of["main"] * 100, share_of["rev"] * 100))
        if main and half:
            worse = [n for n in s["half_tests"] if n in main and n in half and main[n][0] is not None
                     and half[n][0] is not None and main[n][0] > half[n][0]]
            print("%s: tests costlier with more callers: %d" % (s["name"], len(worse)))
            if worse:
                failures.append("%s: %d test(s) have more unresolved calls with more callers, e.g. %s" % (s["name"], len(worse), worse[0]))
    for line in failures:
        print("EVALUATE FAIL " + line)
    print("BUDGET STRESS: ALL CRITERIA MET" if not failures else "BUDGET STRESS: %d CRITERIA FAILED" % len(failures))
    return 0 if not failures else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--profile", choices=["light", "medium", "heavy", "all", "closure_light", "closure_heavy",
                                              "closure"])
    parser.add_argument("--seed", type=int)
    parser.add_argument("--out")
    parser.add_argument("--evaluate", metavar="CHECKER_OUTPUT")
    parser.add_argument("--spec")
    for key in INT_KEYS:
        parser.add_argument("--" + key.replace("_", "-"), dest=key, type=int)
    for key in FLOAT_KEYS:
        parser.add_argument("--" + key.replace("_", "-"), dest=key, type=float)
    args = parser.parse_args()
    if args.evaluate:
        if not args.spec:
            parser.error("--evaluate needs --spec")
        return evaluate(args.evaluate, args.spec)
    if not args.profile or not args.out:
        parser.error("--profile and --out are required")
    overrides = {k: getattr(args, k) for k in INT_KEYS + FLOAT_KEYS}
    profiles = {"all": ["light", "medium", "heavy"], "closure": ["closure_light", "closure_heavy"]}.get(
        args.profile, [args.profile])
    for spec in generate(profiles, args.seed, overrides, args.out):
        print("generated %s: %d tests, estimate %.0f units per entry" % (spec["name"], spec["params"]["tests"],
                                                                          spec["estimated_units_per_entry"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
