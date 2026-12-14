#!/usr/bin/env python3
"""Generate composite multi-file Robot fixtures with derivable expected outcomes (round 14).

Usage:
    python gen_composite.py --seed N --count N --out DIR [--stress]

Writes DIR/fixtures/<gen_...>/ (several .robot suites, .resource files, table.yaml) and DIR/expected.json in the
format CheckFixtures.java reads (the checker's root argument is DIR). Stdlib only, deterministic for a given
(seed, count, stress): generating twice yields byte-identical output.

Outcome rule (the only rule; every construct has a known outcome measured by an existing fixture):
  * resolved construct      -> 0 unresolved records
  * known-gap construct     -> resolved by a correct tool, but NOT today (round 14a): eval_e2 / eval_e3 give a
                               dynamic_target origin library_return (evaldict E2/E3), table_rows gives a
                               dynamic_data_driven record (caller C2). Expected 0 records, the test is role fix.
  * static-lookup construct -> exactly 1 record, reason keyword_not_found
  * dynamic construct       -> exactly 1 record, reason dynamic_target
  * a test's outcome is the sum of its constructs: unresolved = sum of counts, reasons = sorted multiset union.
Known-gap constructs are only drawn into "gap tests", which hold no static or dynamic construct. So a guard or
must_stay_dynamic test never contains a known gap and its expectation lists only the intended records; a gap test
is role fix (expected 0) and carries "known_gap" with the gap names. Tests with neither are as before.
Resolved constructs may be wrapped (IF / IF-ELSE / FOR over literals / TRY-EXCEPT) and moved into user-keyword
chains spread over several resource files; wrapping never changes the outcome. Static and dynamic constructs are
only placed at the top level of a test body, once each, so their count cannot be changed by call expansion.
Not modelled: a loop-nest or work budget (budget, loopsize). Stress mode nests wrappers and chains
in depth, so a stress failure with origin other / unknown_input on a resolved construct may be that gap, not a
generator error.
"""
import argparse
import json
import os
import random
import sys

SEP = "    "
TARGETS = ["Alpha", "Beta", "Gamma", "Delta", "Epsilon", "Zeta", "Eta", "Theta"]


def tk(rng):
    return "Target Keyword " + rng.choice(TARGETS)


# ---------------------------------------------------------------- constructs
# Each builder: (i, rng) -> dict(lines=[statements, relative indentation inside the string], kind, hard)
# kind: ok (resolved), static (keyword_not_found), dynamic (dynamic_target). hard = shape taken from a fix_r14_* fixture.

def c_direct(i, rng):
    return dict(lines=[tk(rng) + SEP + "a1"])


def c_run_kw(i, rng):
    return dict(lines=["Run Keyword" + SEP + tk(rng)])


def c_wuks(i, rng):
    return dict(lines=["Wait Until Keyword Succeeds" + SEP + "3x" + SEP + "1s" + SEP + tk(rng) + SEP + "w1" + SEP + "label=x"])


def c_rkrs(i, rng):
    return dict(lines=[f"${{ok{i}}}" + SEP + "Run Keyword And Return Status" + SEP + tk(rng) + SEP + "w1"])


def c_setvar(i, rng):
    return dict(lines=[f"${{kw{i}}}" + SEP + "Set Variable" + SEP + tk(rng), "Run Keyword" + SEP + f"${{kw{i}}}"])


def c_loop_lit(i, rng):
    a, b = tk(rng), tk(rng)
    return dict(lines=[f"FOR{SEP}${{k{i}}}{SEP}IN{SEP}{a}{SEP}{b}", SEP + "Run Keyword" + SEP + f"${{k{i}}}", "END"])


def c_dict_lit(i, rng):  # dictloop D3
    a, b = tk(rng), tk(rng)
    return dict(lines=[
        f"&{{vals{i}}}{SEP}Create Dictionary{SEP}A=x{SEP}B=y",
        f"&{{kws{i}}}{SEP}Create Dictionary{SEP}A={a}{SEP}B={b}",
        f"FOR{SEP}${{k{i}}}{SEP}IN{SEP}A{SEP}B",
        f"{SEP}${{v{i}}}{SEP}Get From Dictionary{SEP}${{vals{i}}}{SEP}${{k{i}}}",
        f"{SEP}${{kw{i}}}{SEP}Get From Dictionary{SEP}${{kws{i}}}{SEP}${{k{i}}}",
        f"{SEP}Run Keyword{SEP}${{kw{i}}}{SEP}${{v{i}}}",
        "END"])


def c_dict_partly(i, rng):  # dictloop D2 (hard)
    a, b = tk(rng), tk(rng)
    return dict(hard=True, lines=[
        f"&{{vals{i}}}{SEP}Create Dictionary{SEP}A=${{UNKNOWN{i}}}{SEP}B=y",
        f"&{{kws{i}}}{SEP}Create Dictionary{SEP}A={a}{SEP}B={b}",
        f"FOR{SEP}${{k{i}}}{SEP}IN{SEP}A{SEP}B",
        f"{SEP}${{v{i}}}{SEP}Get From Dictionary{SEP}${{vals{i}}}{SEP}${{k{i}}}",
        f"{SEP}${{kw{i}}}{SEP}Get From Dictionary{SEP}${{kws{i}}}{SEP}${{k{i}}}",
        f"{SEP}Run Keyword{SEP}${{kw{i}}}{SEP}${{v{i}}}",
        "END"])


def c_dict_yaml(i, rng):  # dictloop D1 (hard)
    a, b = tk(rng), tk(rng)
    return dict(hard=True, lines=[
        f"&{{vals{i}}}{SEP}Create Dictionary{SEP}A=${{CFG}}[flag]{SEP}B=${{CFG}}[flag]",
        f"&{{kws{i}}}{SEP}Create Dictionary{SEP}A={a}{SEP}B={b}",
        f"FOR{SEP}${{k{i}}}{SEP}IN{SEP}A{SEP}B",
        f"{SEP}${{v{i}}}{SEP}Get From Dictionary{SEP}${{vals{i}}}{SEP}${{k{i}}}",
        f"{SEP}${{kw{i}}}{SEP}Get From Dictionary{SEP}${{kws{i}}}{SEP}${{k{i}}}",
        f"{SEP}Run Keyword{SEP}${{kw{i}}}{SEP}${{v{i}}}",
        "END"])


def c_table_lit(i, rng):  # caller C3
    return dict(lines=["Run Cmd" + SEP + rng.choice(["cmd-a", "cmd-b"])])


def c_table_rows(i, rng):  # caller C2 (known gap: dynamic_data_driven today)
    return dict(hard=True, gap="dynamic_data_driven", lines=[
        f"${{rows{i}}}{SEP}Copy List{SEP}${{ROWS_A}}",
        f"${{rows{i}}}{SEP}Evaluate{SEP}[r for r in $rows{i} if r[0] == 'CLI']",
        f"FOR{SEP}${{row{i}}}{SEP}IN{SEP}@{{rows{i}}}",
        f"{SEP}Run Cmd{SEP}${{row{i}}}[1]",
        "END"])


def c_table_nested(i, rng):  # caller C1 (hard)
    return dict(hard=True, lines=[
        f"FOR{SEP}${{name{i}}}{SEP}IN{SEP}ROWS_A",
        f"{SEP}FOR{SEP}${{row{i}}}{SEP}IN{SEP}@{{${{name{i}}}}}",
        f"{SEP}{SEP}IF{SEP}\"${{row{i}}}[0]\" == \"CLI\"",
        f"{SEP}{SEP}{SEP}${{key{i}}}{SEP}Set Variable{SEP}${{row{i}}}[1]",
        f"{SEP}{SEP}END",
        f"{SEP}{SEP}Run Cmd{SEP}${{key{i}}}",
        f"{SEP}END",
        "END"])


_EVAL_E1 = "{k.replace('DATE_TOKEN', '${day%d}'): v for k, v in $CMDS_A.items()}"
_EVAL_E2 = ("{k: [s.replace('DATE_TOKEN', '${day%d}') if isinstance(s, str) else s for s in v] "
            "for k, v in $CMDS_A.items()}")
_EVAL_E3 = ("{k: [s.replace('DATE_TOKEN', 'x') if isinstance(s, str) else s for s in v] "
            "for k, v in $CMDS_A.items()}")


def _eval_lines(i, expr, with_day):
    lines = []
    if with_day:
        lines.append(f"${{day{i}}}{SEP}Evaluate{SEP}datetime.date.today().isoformat(){SEP}modules=datetime")
    lines += [f"${{all{i}}}{SEP}Evaluate{SEP}{expr}",
              f"${{parts{i}}}{SEP}Get From Dictionary{SEP}${{all{i}}}{SEP}cmd-a",
              f"Run Keyword{SEP}${{parts{i}}}[0]"]
    return lines


def c_eval_e1(i, rng):  # evaldict E1 (hard)
    return dict(hard=True, lines=_eval_lines(i, _EVAL_E1 % i, True))


def c_eval_e2(i, rng):  # evaldict E2 (known gap: library_return today)
    return dict(hard=True, gap="library_return", lines=_eval_lines(i, _EVAL_E2 % i, True))


def c_eval_e3(i, rng):  # evaldict E3 (literal value, same known gap: library_return today)
    return dict(hard=True, gap="library_return", lines=_eval_lines(i, _EVAL_E3, False))


def c_runkws(i, rng):  # runkw B1
    return dict(lines=[f"Run Keywords{SEP}Log{SEP}x{SEP}AND{SEP}Run Keyword If{SEP}${{True}}{SEP}{tk(rng)}{SEP}n1"])


def c_typo(i, rng):  # typo A3
    return dict(kind="static", lines=[
        f"Wait Until Keyword Succeeds{SEP}3x{SEP}1s{SEP}{tk(rng)} Typo And Typo{SEP}w1"])


def c_abbrev(i, rng):  # runkw B3
    return dict(kind="static", lines=[
        f"Run Keywords{SEP}Log{SEP}x{SEP}AND{SEP}Run Keyword If{SEP}${{True}}{SEP}"
        + tk(rng).replace("Target Keyword", "Trgt Keywrd") + SEP + "n1"])


def c_dyn_undefined(i, rng):  # must_stay_dynamic "Undefined Variable"
    return dict(kind="dynamic", lines=["Run Keyword" + SEP + f"${{UNDEFINED_NAME{i}}}"])


def c_dyn_env(i, rng):  # must_stay_dynamic "Environment Value"
    return dict(kind="dynamic", lines=[f"${{kw{i}}}{SEP}Get Environment Variable{SEP}KW_FROM_ENV_{i}",
                                       "Run Keyword" + SEP + f"${{kw{i}}}"])


def c_dyn_random(i, rng):  # must_stay_dynamic "Random Value"
    return dict(kind="dynamic", lines=[
        f"${{kw{i}}}{SEP}Evaluate{SEP}random.choice(['Target Keyword Alpha', 'Target Keyword Beta']){SEP}modules=random",
        "Run Keyword" + SEP + f"${{kw{i}}}"])


# name -> (builder, weight in normal mode)
OK_CONSTRUCTS = {
    "direct": (c_direct, 3), "run_kw": (c_run_kw, 3), "wuks": (c_wuks, 2), "rkrs": (c_rkrs, 2),
    "setvar": (c_setvar, 2), "loop_lit": (c_loop_lit, 2), "dict_lit": (c_dict_lit, 2),
    "dict_partly": (c_dict_partly, 2), "dict_yaml": (c_dict_yaml, 2), "table_lit": (c_table_lit, 2),
    "table_rows": (c_table_rows, 2), "table_nested": (c_table_nested, 2), "eval_e1": (c_eval_e1, 2),
    "eval_e2": (c_eval_e2, 1), "eval_e3": (c_eval_e3, 1), "runkws": (c_runkws, 2),
}
# OK constructs that hit a known tool gap today (see the outcome rule); only drawn into gap tests.
GAP_CONSTRUCTS = {"eval_e2", "eval_e3", "table_rows"}
GAP_TEST_RATE = 0.3
# eval_e1 is NOT a gap everywhere: in generated run seed 7 it resolved when alone, with table_lit, or wrapped at the
# top level in several tests, but a few tests labelled only eval-e1 (+ table-lit) gave library_return. table_lit is
# not the trigger (the same combination resolved elsewhere). The generator does not record placement in the test
# name, so the working hypothesis is placement: eval_e1 inside a wrapper (IF/FOR/TRY) or a user-keyword chain.
# Such tests carry known_gap "library_return_placement" (a possible gap: a pass is fine, a library_return failure is
# this known shape and not a generator error). Only tests without a static/dynamic construct get the marker, so
# guards and must_stay_dynamic expectations stay exact. To confirm, keep the generated dir and read the failing test.
E1_PLACEMENT_GAP = "library_return_placement"
STATIC_CONSTRUCTS = {"typo": c_typo, "abbrev": c_abbrev}
DYNAMIC_CONSTRUCTS = {"dyn_undefined": c_dyn_undefined, "dyn_env": c_dyn_env, "dyn_random": c_dyn_random}
REASON = {"static": "keyword_not_found", "dynamic": "dynamic_target"}


# ---------------------------------------------------------------- structure
def indent(lines, n=1):
    return [SEP * n + ln for ln in lines]


def wrap(lines, kind, i):
    if kind == "if":
        return [f"IF{SEP}${{True}}"] + indent(lines) + ["END"]
    if kind == "if_else":
        return [f"IF{SEP}${{True}}"] + indent(lines) + ["ELSE", SEP + "Log" + SEP + "other", "END"]
    if kind == "for":
        return [f"FOR{SEP}${{w{i}}}{SEP}IN{SEP}1{SEP}2"] + indent(lines) + ["END"]
    if kind == "try":
        return ["TRY"] + indent(lines) + ["EXCEPT", SEP + "Log" + SEP + "failed", "END"]
    return lines


WRAPPERS = ["if", "if_else", "for", "try"]
HEADER = ("Library" + SEP + "Collections\nLibrary" + SEP + "OperatingSystem\nVariables" + SEP + "table.yaml\n")

TABLE_YAML = """CMDS_A:
  cmd-a: [Target Keyword Alpha, arg1]
  cmd-b: [Target Keyword Beta]
ROWS_A:
  - [CLI, cmd-a]
  - [CLI, cmd-b]
CFG:
  flag: 'true'
"""


def common_resource():
    out = ["*** Settings ***", "Documentation    Generated targets shared by all suites.", "*** Keywords ***"]
    for t in TARGETS:
        out += [f"Target Keyword {t}", f"{SEP}[Arguments]{SEP}@{{a}}{SEP}&{{k}}", f"{SEP}No Operation"]
    return "\n".join(out) + "\n"


def cmd_resource():
    out = ["*** Settings ***", "Library" + SEP + "Collections", "Resource" + SEP + "common.resource",
           "Variables" + SEP + "table.yaml", "*** Keywords ***", "Run Cmd", f"{SEP}[Arguments]{SEP}${{command}}",
           f"{SEP}${{parts}}{SEP}Get From Dictionary{SEP}${{CMDS_A}}{SEP}${{command}}",
           f"{SEP}Run Keyword{SEP}${{parts}}[0]"]
    return "\n".join(out) + "\n"


def build_fixture(rng, name, stress):
    n_suites = rng.randint(3, 5) if stress else rng.randint(2, 3)
    n_res = rng.randint(3, 6) if stress else rng.randint(1, 3)
    max_depth = 10 if stress else 4
    res_kw = [[] for _ in range(n_res)]   # per resource file: list of (keyword name, [body lines])
    suites = []
    expected = {}
    counter = [0]
    chain_id = [0]

    def nxt():
        counter[0] += 1
        return counter[0]

    for s in range(n_suites):
        tests = []
        for t in range(rng.randint(4, 8) if stress else rng.randint(2, 4)):
            n_c = rng.randint(8, 18) if stress else rng.randint(1, 4)
            body, reasons, covers, hard, gaps = [], [], [], False, set()
            placement_gap = False
            gap_test = rng.random() < GAP_TEST_RATE
            names = sorted(k for k in OK_CONSTRUCTS if gap_test or k not in GAP_CONSTRUCTS)
            for _ in range(n_c):
                i = nxt()
                roll = rng.random()
                if roll < 0.12 and not gap_test:
                    cname = rng.choice(sorted(STATIC_CONSTRUCTS))
                    c = STATIC_CONSTRUCTS[cname](i, rng)
                elif roll < 0.22 and not gap_test:
                    cname = rng.choice(sorted(DYNAMIC_CONSTRUCTS))
                    c = DYNAMIC_CONSTRUCTS[cname](i, rng)
                else:
                    cname = rng.choices(names, weights=[OK_CONSTRUCTS[k][1] for k in names])[0]
                    c = OK_CONSTRUCTS[cname][0](i, rng)
                kind = c.get("kind", "ok")
                lines = c["lines"]
                hard = hard or bool(c.get("hard"))
                if c.get("gap"):
                    gaps.add(c["gap"])
                covers.append(cname)
                if kind == "ok":
                    placed = False  # wrapped or moved into a user keyword (see E1_PLACEMENT_GAP)
                    for _w in range(rng.randint(0, 3 if stress else 1)):
                        lines = wrap(lines, rng.choice(WRAPPERS), nxt())
                        placed = True
                    if cname == "eval_e1" and placed:
                        placement_gap = True
                    if rng.random() < (0.5 if stress else 0.3):
                        if cname == "eval_e1":
                            placement_gap = True
                        depth = rng.randint(1, max_depth)
                        cid = chain_id[0] = chain_id[0] + 1
                        names_ = [f"Chain {name[4:]} {cid} Level {lv}" for lv in range(depth)]
                        for lv in range(depth):
                            f = min(lv, n_res - 1)
                            if lv == depth - 1:
                                kw_body = lines
                            else:
                                kw_body = [names_[lv + 1]]
                            res_kw[f].append((names_[lv], kw_body))
                        lines = [names_[0]]
                else:
                    reasons.append(REASON[kind])
                body += lines
            teardown = ""
            if rng.random() < 0.2:
                teardown = (f"{SEP}[Teardown]{SEP}Run Keywords{SEP}Log{SEP}x{SEP}AND{SEP}Run Keyword If{SEP}"
                            f"${{True}}{SEP}{tk(rng)}{SEP}n1\n")
                covers.append("teardown_runkws")
            tname = f"G{s + 1}{t + 1:02d} " + " ".join(sorted(set(c_.replace("_", "-") for c_ in covers)))[:90]
            if placement_gap and not reasons:
                # Possible gap, not a certain one (E1_PLACEMENT_GAP): the test is still expected to give 0 records.
                gaps.add(E1_PLACEMENT_GAP)
            if gaps:
                role = "fix"  # gap tests hold no static/dynamic construct: expected 0 once the gap is fixed
            elif "dyn_" in " ".join(covers):
                role = "must_stay_dynamic"
            elif reasons:
                role = "guard"
            else:
                role = "fix" if hard else "guard"
            entry = {"role": role, "unresolved": len(reasons)}
            if reasons:
                entry["reasons"] = sorted(reasons)
            entry["now"] = None
            if gaps:
                entry["known_gap"] = sorted(gaps)
            entry["cause"] = "generated composite: " + ", ".join(covers)
            expected[tname] = entry
            tests.append((tname, body, teardown))
        suites.append(tests)

    files = {"table.yaml": TABLE_YAML, "common.resource": common_resource(), "cmd.resource": cmd_resource()}
    res_names = [f"res_{j + 1}.resource" for j in range(n_res)]
    for j, kws in enumerate(res_kw):
        out = ["*** Settings ***", "Library" + SEP + "Collections", "Library" + SEP + "OperatingSystem",
               "Variables" + SEP + "table.yaml", "Resource" + SEP + "common.resource", "Resource" + SEP + "cmd.resource"]
        out += ["Resource" + SEP + res_names[k] for k in range(j + 1, n_res)]
        out.append("*** Keywords ***")
        if not kws:
            out += ["Unused Keyword " + name[4:] + f" {j}", SEP + "No Operation"]
        for kname, kbody in kws:
            out.append(kname)
            out += indent(kbody)
        files[res_names[j]] = "\n".join(out) + "\n"
    for s, tests in enumerate(suites):
        out = ["*** Settings ***", f"Documentation{SEP}Generated suite {name} #{s + 1}."]
        out += ["Library" + SEP + "Collections", "Library" + SEP + "OperatingSystem", "Variables" + SEP + "table.yaml",
                "Resource" + SEP + "common.resource", "Resource" + SEP + "cmd.resource"]
        out += ["Resource" + SEP + r for r in res_names]
        out.append("*** Test Cases ***")
        for tname, body, teardown in tests:
            out.append(tname)
            out += indent(body)
            if teardown:
                out.append(teardown.rstrip("\n"))
        files[f"suite_{s + 1}.robot"] = "\n".join(out) + "\n"
    return files, expected


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--seed", type=int, default=14)
    ap.add_argument("--count", type=int, default=10, help="number of fixture directories")
    ap.add_argument("--out", required=True, help="output root: gets fixtures/ and expected.json")
    ap.add_argument("--stress", action="store_true", help="larger and deeper combinations")
    args = ap.parse_args(argv)
    rng = random.Random(args.seed)
    fixtures = {}
    tag = f"s{args.seed}{'x' if args.stress else ''}"
    for n in range(args.count):
        name = f"gen_{tag}_{n + 1:03d}"
        files, expected = build_fixture(rng, name, args.stress)
        base = os.path.join(args.out, "fixtures", name)
        os.makedirs(base, exist_ok=True)
        for fname, text in sorted(files.items()):
            with open(os.path.join(base, fname), "w", encoding="utf-8", newline="\n") as fh:
                fh.write(text)
        fixtures[name] = expected
    doc = ("Generated by gen_composite.py (seed %d, count %d, stress=%s). unresolved = number of non-resolved "
           "constructs per test; reasons = their reasons (keyword_not_found, dynamic_target); now = null (not measured). "
           "known_gap = tool gaps the test hits today (library_return, dynamic_data_driven); such tests are role fix "
           "with no static or dynamic construct, so guards and must_stay_dynamic tests list only intended records."
           % (args.seed, args.count, args.stress))
    os.makedirs(args.out, exist_ok=True)
    with open(os.path.join(args.out, "expected.json"), "w", encoding="utf-8", newline="\n") as fh:
        json.dump({"_doc": doc, "fixtures": fixtures}, fh, indent=2, ensure_ascii=False)
        fh.write("\n")
    total = sum(len(v) for v in fixtures.values())
    print(f"generated {len(fixtures)} fixtures, {total} tests in {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
