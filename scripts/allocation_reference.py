#!/usr/bin/env python3
"""Reference implementation of ALLOC-RSD-1, written from docs/design/allocation.md without looking at the Java code.

Usage: allocation_reference.py INPUT_DIR OUTPUT_DIR
For every canonical snapshot x.json it writes the expected details to x.tsv and prints both digests. The golden
files in backend/src/test/resources/allocation come from it.

Usage: allocation_reference.py --verify RUN_FILE
Calculates an exported run (GET /api/admin/allocation-runs/{id}/export) again and compares every detail.
"""
import hashlib
import json
import sys
from collections import Counter
from pathlib import Path

VERSION = "ALLOC-RSD-1"
COLUMNS = ("sequence_no", "student_id", "major_id", "match_type", "topic_id", "teacher_id", "preference_rank",
           "application_id", "candidate_count", "drawn_index", "preference_misses", "unmatched_reason_code")
# Why a topic cannot be given to a student, in the order of the checks, and the code that is reported.
MISS_CODES = {
    "topic missing": "NOT_ASSIGNABLE",
    "major not open": "NOT_ASSIGNABLE",
    "excluded": "NOT_ASSIGNABLE",
    "teacher full": "TOPIC_FULL",
    "topic full": "TOPIC_FULL",
    "major quota full": "MAJOR_QUOTA_FULL",
}


class JavaRandom:
    """java.util.Random as specified by its Javadoc, reduced to nextInt(bound)."""

    MULTIPLIER = 0x5DEECE66D
    INCREMENT = 0xB
    MASK = (1 << 48) - 1

    def __init__(self, seed):
        self.state = (seed ^ self.MULTIPLIER) & self.MASK
        self.rejections = 0

    def next31(self):
        self.state = (self.state * self.MULTIPLIER + self.INCREMENT) & self.MASK
        return self.state >> 17

    def next_int(self, bound):
        if not 0 < bound < 1 << 31:
            raise ValueError("bound out of range")
        bits = self.next31()
        if bound & (bound - 1) == 0:
            return (bound * bits) >> 31
        # Java detects this case by the overflow of a 32-bit int.
        while bits - bits % bound + bound - 1 >= 1 << 31:
            self.rejections += 1
            bits = self.next31()
        return bits % bound


def integer(value):
    if type(value) is not int or not 0 <= value < 1 << 53:
        raise ValueError(f"not an integer in the allowed range: {value!r}")
    return value


def records(items, fields, key):
    """The items with exactly these integer fields, in the total order given by the key fields."""
    rows = sorted(({f: integer(item[f]) for f in fields} for item in items), key=lambda r: [r[k] for k in key])
    if len({tuple(r[k] for k in key) for r in rows}) < len(rows):
        raise ValueError(f"duplicate {key}")
    return rows


def canonical_input(data):
    topics = records(data["topics"], ("topic_id", "teacher_id", "remaining"), ("topic_id",))
    majors = {t["topic_id"]: t["majors"] for t in data["topics"]}
    for topic in topics:
        topic["majors"] = records(majors[topic["topic_id"]], ("major_id", "remaining"), ("major_id",))
    return dumps({
        "batch_id": integer(data["batch_id"]),
        "round_id": integer(data["round_id"]),
        "rules": {"preference_limit": integer(data["rules"]["preference_limit"])},
        "students": records(data["students"], ("student_id", "major_id"), ("student_id",)),
        "preferences": records(data["preferences"], ("application_id", "student_id", "topic_id", "rank"),
                               ("student_id", "rank", "application_id")),
        "topics": topics,
        "teachers": records(data["teachers"], ("teacher_id", "remaining"), ("teacher_id",)),
        "exclusions": records(data["exclusions"], ("student_id", "topic_id"), ("student_id", "topic_id")),
    })


def canonical_snapshot(snapshot):
    if snapshot["algorithm_version"] != VERSION:
        raise ValueError("unknown algorithm version")
    if snapshot["seed"] >= 1 << 48:
        raise ValueError("the seed has more than 48 bits")
    return (f'{{"algorithm_version":"{VERSION}","input":{canonical_input(snapshot["input"])},'
            f'"seed":{integer(snapshot["seed"])}}}')


def dumps(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"))


def allocate(snapshot, branches):
    """Returns one tuple per student in processing order; counts the executed branches in a Counter."""
    data = snapshot["input"]
    rng = JavaRandom(snapshot["seed"])
    order = sorted((s["student_id"], s["major_id"]) for s in data["students"])
    for i in range(len(order) - 1, 0, -1):
        j = rng.next_int(i + 1)
        order[i], order[j] = order[j], order[i]

    teacher_left = {t["teacher_id"]: t["remaining"] for t in data["teachers"]}
    topic_left = {t["topic_id"]: t["remaining"] for t in data["topics"]}
    major_left = {(t["topic_id"], m["major_id"]): m["remaining"] for t in data["topics"] for m in t["majors"]}
    teacher_of = {t["topic_id"]: t["teacher_id"] for t in data["topics"]}
    excluded = {(e["student_id"], e["topic_id"]) for e in data["exclusions"]}
    preferences = {}
    for p in sorted(data["preferences"], key=lambda p: (p["rank"], p["application_id"])):
        preferences.setdefault(p["student_id"], []).append(p)

    def miss(student, major, topic):
        if topic not in topic_left:
            return "topic missing"
        if (topic, major) not in major_left:
            return "major not open"
        if (student, topic) in excluded:
            return "excluded"
        if teacher_left[teacher_of[topic]] == 0:
            return "teacher full"
        if topic_left[topic] == 0:
            return "topic full"
        if major_left[topic, major] == 0:
            return "major quota full"
        return None

    rows = []
    for sequence_no, (student, major) in enumerate(order, 1):
        topic = rank = application = count = drawn = reason = None
        misses = []
        for position, preference in enumerate(preferences.get(student, []), 1):
            why = miss(student, major, preference["topic_id"])
            if why is None:
                match_type = "ALLOCATION_PREFERENCE"
                topic, rank, application = preference["topic_id"], position, preference["application_id"]
                branches["preference hit, " + ("first" if position == 1 else "later")] += 1
                break
            branches["preference miss, " + why] += 1
            misses.append(f"{position}:{MISS_CODES[why]}")
        if topic is None:
            candidates = []
            for candidate in sorted(topic_left):
                why = miss(student, major, candidate)
                if why is None:
                    candidates.append(candidate)
                else:
                    branches["no candidate, " + why] += 1
            count = len(candidates)
            if candidates:
                match_type = "ALLOCATION_RANDOM"
                drawn = rng.next_int(count)
                topic = candidates[drawn]
                kind = "one" if count == 1 else "power of two" if count & (count - 1) == 0 else "other"
                branches["random draw, candidates: " + kind] += 1
            else:
                match_type, reason = "UNASSIGNED", "NO_ASSIGNABLE_TOPIC"
                branches["unassigned"] += 1
        teacher = teacher_of.get(topic)
        if topic is not None:
            teacher_left[teacher] -= 1
            topic_left[topic] -= 1
            major_left[topic, major] -= 1
        rows.append((sequence_no, student, major, match_type, topic, teacher, rank, application, count, drawn,
                     ",".join(misses), reason))
    branches["rejected random numbers"] += rng.rejections
    return rows


def sha256(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def camel_case(name):
    first, *others = name.split("_")
    return first + "".join(other.capitalize() for other in others)


def verify(run_file):
    run = json.loads(Path(run_file).read_text(encoding="utf-8"))
    snapshot = json.loads(run["snapshot"])
    if canonical_snapshot(snapshot) != run["snapshot"]:
        sys.exit("The snapshot is not canonical")
    if sha256(run["snapshot"]) != run["snapshotSha256"] or \
            sha256(canonical_input(snapshot["input"])) != run["inputSha256"]:
        sys.exit("The snapshot does not have the saved digests")
    if snapshot["seed"] != run["seed"]:
        sys.exit("The run has another seed than its snapshot")
    expected = allocate(snapshot, Counter())
    if len(expected) != len(run["details"]):
        sys.exit(f"{len(run['details'])} details instead of {len(expected)}")
    for row, detail in zip(expected, run["details"]):
        for column, value in zip(COLUMNS, row):
            if detail[camel_case(column)] != value:
                sys.exit(f"sequence_no {row[0]}, {column}: {detail[camel_case(column)]!r} instead of {value!r}")
    print(f"Run {run['runId']}: both digests and all {len(expected)} details are the same")


def main(input_dir, output_dir):
    output_dir = Path(output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)
    for path in sorted(Path(input_dir).glob("*.json")):
        raw = path.read_bytes()
        try:
            snapshot = json.loads(raw.decode("utf-8"))
            text = canonical_snapshot(snapshot)
        except (KeyError, TypeError, ValueError) as error:
            sys.exit(f"{path}: invalid snapshot: {error!r}")
        if text.encode("utf-8") != raw:
            sys.exit(f"{path}: not canonical")
        lines = [COLUMNS, *allocate(snapshot, Counter())]
        output = "".join("\t".join("" if v is None else str(v) for v in line) + "\n" for line in lines)
        (output_dir / f"{path.stem}.tsv").write_bytes(output.encode("utf-8"))
        print(path.stem, sha256(canonical_input(snapshot["input"])), sha256(text))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    if sys.argv[1] == "--verify":
        verify(sys.argv[2])
    else:
        main(*sys.argv[1:])
