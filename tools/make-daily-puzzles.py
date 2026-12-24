#!/usr/bin/env python3
"""Writes the daily Connect Four puzzles: app/src/main/assets/daily/connect_four.txt

Each line is "<columns played so far, 0-6> <moves the player needs to win>". Every position has
exactly one first move that still wins in that many moves, and is never just a forced block.
DailyPuzzlesTest checks every line again with the app's own solver.
"""
import random, sys

EASY, HARD, STRIDE = 228, 172, 7
OUT = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/daily/connect_four.txt"
bottom = lambda c: 1 << (c * STRIDE)
open_ = lambda mask, c: not mask & (1 << (c * STRIDE + 5))
drop = lambda mask, c: (mask + bottom(c)) & (((1 << 6) - 1) << (c * STRIDE))


def four(discs):
    return any((q := discs & (discs >> s)) & (q >> (2 * s)) for s in (1, STRIDE, STRIDE - 1, STRIDE + 1))


def wins(mine, mask, moves, memo):
    """True when the side to move, holding [mine], can force four within [moves] of its own moves."""
    key = (mine, mask, moves)
    if key not in memo:
        cols = [c for c in (3, 2, 4, 1, 5, 0, 6) if open_(mask, c)]
        memo[key] = any(four(mine | drop(mask, c)) for c in cols) or (
            moves > 1 and any(keeps(mine, mask, c, moves, memo) for c in cols))
    return memo[key]


def keeps(mine, mask, c, moves, memo):
    disc = drop(mask, c)
    mine, mask = mine | disc, mask | disc
    if four(mine):
        return True
    theirs, replies = mask ^ mine, [r for r in range(7) if open_(mask, r)]
    if moves == 1 or not replies or any(four(theirs | drop(mask, r)) for r in replies):
        return False
    return all(wins(mine, mask | drop(mask, r), moves - 1, memo) for r in replies)


rng, found = random.Random(20261224), {2: [], 3: []}
need = {2: EASY, 3: HARD}
while any(len(found[n]) < need[n] for n in need):
    mine = theirs = mask = 0
    line = ""
    for _ in range(rng.choice(range(10, 21, 2))):
        c = rng.choice([c for c in range(7) if open_(mask, c)])
        disc = drop(mask, c)
        if four(mine | disc):
            break
        mine, theirs, mask, line = theirs, mine | disc, mask | disc, line + str(c)
    else:
        cols = [c for c in range(7) if open_(mask, c)]
        memo = {}
        if any(four(theirs | drop(mask, c)) for c in cols) or wins(mine, mask, 1, memo):
            continue
        for n in (2, 3):
            keys = [c for c in cols if keeps(mine, mask, c, n, memo)]
            if keys:
                if len(keys) == 1 and len(found[n]) < need[n] and line not in found[n]:
                    found[n].append(line)
                break

with open(OUT, "w") as out:
    out.writelines(f"{line} {n}\n" for n in (2, 3) for line in found[n])
print(len(found[2]), "easy,", len(found[3]), "hard")
