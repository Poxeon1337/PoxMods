// PoxBattle opponent: decides p2's choice by playing turns ahead on copies of the battle with the real engine.
// The opponent never reads p1's hidden parts directly: the Java side passes a view (what it may see) and guesses
// (likely sets from Delta ranked usage); every copy gets p1's hidden parts replaced by those guesses first.
(function () {
	'use strict';
	const PB = globalThis.PB;
	let cloneN = 0;

	function rnd(n) { return Math.floor(Math.random() * n); }
	function seed() { return [rnd(65536), rnd(65536), rnd(65536), rnd(65536)].join(','); }

	// Position value for p2 (bigger is better for the opponent).
	function value(id) {
		const f = JSON.parse(PB.features(id));
		if (f.ended) return !f.winner ? 0 : (f.winner === P2NAME ? 1000 : -1000);
		const a = f.p2, b = f.p1;
		return (a.hp - b.hp) * 100 + (a.alive - b.alive) * 60 + (a.boosts - b.boosts) * 8
			- (a.status - b.status) * 12 - (a.hazards - b.hazards) * 10;
	}
	let P2NAME = '';

	function copy(snap, view) {
		const id = 'ai' + (cloneN++);
		PB.cloneFrom(snap, id, seed());
		if (view && view.guesses) PB.applyGuesses(id, 'p1', JSON.stringify(view.guesses));
		return id;
	}

	function p1Choices(id, view) {
		let c = JSON.parse(PB.choices(id, 'p1'));
		if (view && view.hiddenSlots && view.hiddenSlots.length)
			c = c.filter(x => !(x.startsWith('switch ') && view.hiddenSlots.includes(+x.substring(7))));
		return c.length ? c : ['default'];
	}

	// Greedy reply: the choice with the best one-turn result for that side (one sample each).
	function greedy(snap, side, view, budgetEnd, movesOnly) {
		const tmp = copy(snap, view);
		const opts = side === 'p2' ? JSON.parse(PB.choices(tmp, 'p2')) : p1Choices(tmp, view);
		PB.close(tmp);
		const list = movesOnly ? opts.filter(o => o.startsWith('move')) : opts;
		if (list.length) opts.splice(0, opts.length, ...list);
		if (!opts.length) return 'default';
		let best = opts[0], bestV = -1e9;
		for (const o of opts) {
			if (Date.now() > budgetEnd) break;
			const id = copy(snap, view);
			if (side === 'p2') PB.step(id, 'default', o); else PB.step(id, o, 'default');
			const v = (side === 'p2' ? 1 : -1) * value(id);
			PB.close(id);
			if (v > bestV) { bestV = v; best = o; }
		}
		return best;
	}

	// level: 'easy' | 'medium' | 'hard' | 'expert'
	function decide(battleId, levelName, viewJson, budgetMs, p2Name) {
		P2NAME = p2Name || '';
		const view = viewJson ? JSON.parse(viewJson) : {};
		const mine = JSON.parse(PB.choices(battleId, 'p2'));
		if (!mine.length) return '';
		if (mine.length === 1) return mine[0];
		if (mine[0].startsWith('team ')) return 'team ' + (view.lead || 1);

		if (levelName === 'easy') {
			const moves = mine.filter(c => c.startsWith('move') && !c.endsWith('mega'));
			if (moves.length && Math.random() < 0.85) return moves[rnd(moves.length)];
			return mine[rnd(mine.length)];
		}

		const snap = PB.snapshot(battleId);
		const end = Date.now() + Math.max(200, budgetMs || 1500);
		const probe = copy(snap, view);
		const theirs = p1Choices(probe, view);
		PB.close(probe);

		const samples = levelName === 'medium' ? 1 : 2;
		const totals = new Map(), worst = new Map(), counts = new Map();
		for (const c of mine) { totals.set(c, 0); worst.set(c, 1e9); counts.set(c, 0); }

		// The player's likely answers: every option tried once against a neutral move, best first.
		let likely = theirs;
		if (levelName !== 'medium' && theirs.length > 4) {
			const scored = theirs.map(o => { const id = copy(snap, view); PB.step(id, o, mine[0]); const v = -value(id); PB.close(id); return [o, v]; });
			scored.sort((x, y) => y[1] - x[1]);
			likely = scored.slice(0, levelName === 'expert' ? 4 : 3).map(x => x[0]);
			const rest = scored.slice(likely.length).map(x => x[0]);
			if (rest.length) likely.push(rest[rnd(rest.length)]);
		}

		// Medium: the player is assumed to pick a random option. Hard / expert: the likely answers are tried,
		// expert also plays one more turn (both sides greedy, moves only) before judging the position.
		// When the time is up, the remaining options still get one quick look so nothing is left unjudged.
		let round = 0;
		while (true) {
			let late = false;
			for (const c of mine) {
				late = Date.now() > end;
				if (late && counts.get(c) > 0) continue;
				const replies = (levelName === 'medium' || late) ? [theirs[rnd(theirs.length)]] : likely;
				const deep = levelName === 'expert' && !late;
				let sum = 0, min = 1e9;
				for (const r of replies) {
					let acc = 0;
					const k = late ? 1 : samples;
					for (let s = 0; s < k; s++) {
						const id = copy(snap, view);
						PB.step(id, r, c);
						if (deep && !JSON.parse(PB.features(id)).ended) {
							const mid = PB.snapshot(id);
							PB.step(id, greedy(mid, 'p1', null, end, true), greedy(mid, 'p2', null, end, true));
						}
						acc += value(id);
						PB.close(id);
					}
					const v = acc / k;
					sum += v; if (v < min) min = v;
				}
				totals.set(c, totals.get(c) + sum / replies.length);
				worst.set(c, Math.min(worst.get(c), min));
				counts.set(c, counts.get(c) + 1);
			}
			round++;
			if (late || Date.now() > end) break;
			if (levelName === 'medium' && round >= 3) break;
		}

		// Expert and hard weigh the worst reply too (the player chooses at the same time and may predict).
		const w = levelName === 'expert' ? 0.4 : levelName === 'hard' ? 0.25 : 0;
		let best = mine[0], bestV = -1e18;
		for (const c of mine) {
			const n = counts.get(c);
			if (!n) continue;
			const v = (1 - w) * totals.get(c) / n + w * worst.get(c);
			if (v > bestV) { bestV = v; best = c; }
		}
		return best;
	}

	// --- whole battles played by the program (mass simulation, scenario checks) ----------------------------------
	// Both sides choose with the same quick rule: every option is tried once on a copy against the other side's
	// first option, the best result is taken. noise > 0 adds a little chance so battles differ; noise 0 makes the
	// choice depend on the position only (scenarios: the same choices always lead to the same battle).
	const sims = new Map();

	function quick(id, side, noise) {
		const opts = JSON.parse(PB.choices(id, side));
		if (!opts.length) return 'default';
		if (opts[0].startsWith('team ')) return side === 'p1' || !noise ? opts[0] : opts[rnd(opts.length)];
		if (opts.length === 1) return opts[0];
		const snap = PB.snapshot(id);
		const sign = side === 'p2' ? 1 : -1;
		const now = sign * value(id);
		let best = opts[0], bestV = -1e9;
		const tryAll = list => {
			for (const o of list) {
				// noise 0: the copies always get the same dice, so the same position always gives the same choice
				const c = 'ai' + (cloneN++);
				PB.cloneFrom(snap, c, noise ? seed() : '11,22,33,44');
				if (side === 'p2') PB.step(c, 'default', o); else PB.step(c, o, 'default');
				const v = sign * value(c) + (noise ? Math.random() * noise : 0);
				PB.close(c);
				if (v > bestV) { bestV = v; best = o; }
			}
		};
		// moves first; switching is only looked at when no move does anything for the position (saves most of the time)
		const moves = opts.filter(o => !o.startsWith('switch '));
		tryAll(moves.length ? moves : opts);
		if (moves.length && moves.length < opts.length && bestV < now + 2) tryAll(opts.filter(o => o.startsWith('switch ')));
		return best;
	}

	function simStart(format, team1, team2) {
		const id = 'sim' + (cloneN++);
		PB.start(id, format, 'A', team1, 'B', team2, seed());
		sims.set(id, {first: '', moves: {}, steps: 0});
		return id;
	}

	// One step of a simulated battle; '' while it goes on, else the result as JSON.
	function simTurn(id) {
		const s = sims.get(id);
		P2NAME = 'B';
		const c1 = quick(id, 'p1', 6), c2 = quick(id, 'p2', 6);
		const before = JSON.parse(PB.state(id));
		const act = before.p1.active && before.p1.active[0];
		if (act && c1.startsWith('move ')) {
			const mv = act.moves[parseInt(c1.substring(5)) - 1];
			if (mv) { const k = act.species + '|' + mv.name; s.moves[k] = (s.moves[k] || 0) + 1; }
		}
		PB.step(id, c1, c2);
		s.steps++;
		const st = JSON.parse(PB.state(id));
		if (!s.first) { const f = st.p1.team.find(p => p.fainted); if (f) s.first = f.species; }
		const f = JSON.parse(PB.features(id));
		if (!f.ended && s.steps < 400) return '';
		const res = {winner: f.winner === 'A' ? 'p1' : f.winner === 'B' ? 'p2' : '', turns: st.turn, first: s.first, moves: s.moves,
			left1: st.p1.team.filter(p => !p.fainted).length, left2: st.p2.team.filter(p => !p.fainted).length,
			fainted: st.p1.team.filter(p => p.fainted).map(p => p.species)};
		PB.close(id);
		sims.delete(id);
		return JSON.stringify(res);
	}

	function simStop(id) { if (sims.has(id)) { PB.close(id); sims.delete(id); } return ''; }

	// --- scenarios: a late position of a played-out battle that the player can win for sure -----------------------
	// The opponent of a scenario always answers with quick(.., 0): no chance in its choice, and the battle's dice
	// are fixed by the seed. scenVerify plays the position once with the same rule for the player; when that wins,
	// the line is a proof (the same choices give the same battle again) and is kept as the solution.
	function fixed(id, side, p2name) { P2NAME = p2name; return quick(id, side, 0); }

	function scenStart(format, team1, team2, n1, n2) {
		const id = 'scn' + (cloneN++);
		PB.start(id, format, n1, team1, n2, team2, seed());
		sims.set(id, {p2: n2, steps: 0});
		return id;
	}

	const hasMove = (id, side) => JSON.parse(PB.choices(id, side)).some(o => o.startsWith('move '));

	// Plays the battle on; '' = go on, 'ended' = over before a good position came, 'ready' = stop here.
	function scenTurn(id, lo, hi) {
		const s = sims.get(id);
		if (lo === undefined || lo === null) { lo = -30; hi = 220; }
		P2NAME = s.p2;
		PB.step(id, quick(id, 'p1', 6), quick(id, 'p2', 6));
		s.steps++;
		const f = JSON.parse(PB.features(id));
		if (f.ended || s.steps > 300) { PB.close(id); sims.delete(id); return 'ended'; }
		// a late position in which the player is not clearly behind (those are rarely winnable) and not far ahead
		const adv = -value(id);
		if (f.p1.alive <= 3 && f.p2.alive <= 3 && f.p1.alive >= 2 && f.p2.alive >= 1 && adv >= lo && adv <= hi
			&& s.steps >= (s.next || 0) && hasMove(id, 'p1') && hasMove(id, 'p2')) return 'ready';
		return '';
	}

	function scenBegin(id, seedStr) {
		const s = sims.get(id);
		s.snap = PB.snapshot(id);
		s.seed = seedStr;
		s.v = 'scv' + (cloneN++);
		PB.cloneFrom(s.snap, s.v, seedStr);
		s.line = [];
		s.n = 0;
		P2NAME = s.p2;
		s.adv = Math.round(-value(id));
		const f = JSON.parse(PB.features(id));
		s.left = [f.p1.alive, f.p2.alive];
		const st = JSON.parse(PB.state(id));
		const names = side => st[side].team.filter(p => !p.fainted).map(p => p.species);
		s.names = [names('p1'), names('p2')];
		return String(s.adv);
	}

	// One turn of the check; '' = go on, 'no' = this line does not win, else the scenario as JSON.
	function scenVerify(id, maxLine) {
		const s = sims.get(id);
		const c1 = fixed(s.v, 'p1', s.p2), c2 = fixed(s.v, 'p2', s.p2);
		if (c1 !== 'default') {
			const st = JSON.parse(PB.state(s.v));
			const act = st.p1.active && st.p1.active[0];
			let text = c1;
			if (c1.startsWith('move ') && act) {
				const mv = act.moves[parseInt(c1.substring(5)) - 1];
				text = act.species + ': ' + (mv ? mv.name : c1) + (c1.includes('mega') ? ' (Mega)' : '');
			} else if (c1.startsWith('switch ')) {
				const p = st.p1.team[parseInt(c1.substring(7)) - 1];
				text = 'Switch to ' + (p ? p.species : c1.substring(7));
			}
			s.line.push({turn: st.turn, text: text, choice: c1});
		}
		PB.step(s.v, c1, c2);
		s.n++;
		const f = JSON.parse(PB.features(s.v));
		if (!f.ended && s.n < 150) return '';
		const won = f.ended && f.winner && f.winner !== s.p2 && !(maxLine > 0 && s.line.length > maxLine);
		PB.close(s.v);
		s.v = null;
		// not won: the played-out battle goes on, a later position of it is tried
		if (!won) { s.next = s.steps + 2; return 'no'; }
		PB.close(id);
		sims.delete(id);
		return JSON.stringify({snap: s.snap, seed: s.seed, line: s.line, adv: s.adv, left: s.left, names: s.names});
	}

	// A battle played again from a replay (same dice, the saved choices) up to one step: the position for a scenario.
	function scenFromReplay(format, team1, team2, n1, n2, seedStr, picksJson) {
		const id = 'scn' + (cloneN++);
		PB.start(id, format, n1, team1, n2, team2, seedStr);
		for (const p of JSON.parse(picksJson)) { const err = PB.choose(id, p[0], p[1]); if (err) { PB.close(id); return ''; } }
		const f = JSON.parse(PB.features(id));
		if (f.ended || !hasMove(id, 'p1')) { PB.close(id); return ''; }
		sims.set(id, {p2: n2, steps: 0});
		return id;
	}

	// The position without a proof (a replay position no winning line was found for); ends the search.
	function scenKeep(id) {
		const s = sims.get(id);
		const out = JSON.stringify({snap: s.snap, seed: s.seed, line: [], adv: s.adv, left: s.left, names: s.names});
		PB.close(id);
		sims.delete(id);
		return out;
	}

	function scenStop(id) { const s = sims.get(id); if (s) { if (s.v) PB.close(s.v); PB.close(id); sims.delete(id); } return ''; }

	// --- advice on a described position (a battle played elsewhere; see PB.position) ---------------------------
	// The side "mine" is p2 here, so the same search as the opponent's is used for it. Returns JSON:
	// {choice: 'move', move: <id>, slot: n, mega: bool} or {choice: 'switch', uuid: <uuid>} (+ ms, and 'values' of
	// the switch targets when one had to be picked), or {choice: 'none', why}.
	function advise(posJson) {
		const t0 = Date.now();
		const pos = JSON.parse(posJson);
		const req = pos.request || {};
		const team = (pos.mine && pos.mine.team) || [];
		P2NAME = 'B';
		if (req.forceSwitch) {
			// who comes in for a fainted Pokemon: each one is tried as the active one, two turns played by the quick rule
			const cands = team.filter(x => !x.active && !x.fainted && x.hp !== 0);
			if (!cands.length) return JSON.stringify({choice: 'none', why: 'nobody left to switch to'});
			let best = null, bestV = -1e18;
			const values = {};
			for (const c of cands) {
				const copyPos = JSON.parse(posJson);
				copyPos.request = {};
				for (const x of copyPos.mine.team) { const was = x.active; x.active = x.uuid === c.uuid; if (was && !x.active) { x.fainted = true; x.hp = 0; } }
				const id = 'adv' + (cloneN++);
				let v = -1e9;
				try {
					PB.position(id, JSON.stringify(copyPos), '11,22,33,44');
					for (let t = 0; t < 2; t++) {
						if (JSON.parse(PB.features(id)).ended) break;
						PB.step(id, quick(id, 'p1', 0), quick(id, 'p2', 0));
					}
					v = value(id);
				} catch (e) { /* this one cannot be judged */ }
				PB.close(id);
				values[c.uuid] = Math.round(v);
				if (v > bestV) { bestV = v; best = c; }
			}
			return JSON.stringify({choice: 'switch', uuid: best.uuid, values: values, ms: Date.now() - t0});
		}
		const id = 'adv' + (cloneN++);
		PB.position(id, posJson, seed());
		try {
			const mine = JSON.parse(PB.choices(id, 'p2'));
			if (!mine.length) return JSON.stringify({choice: 'none', why: 'no choice in this position'});
			let c = decide(id, pos.level || 'hard', '{}', pos.budgetMs || 1500, 'B');
			if (c.endsWith(' mega') && !req.canMega) c = c.substring(0, c.length - 5);
			const st = JSON.parse(PB.state(id));
			if (c.startsWith('switch ')) {
				if (req.trapped) return JSON.stringify({choice: 'none', why: 'trapped'});
				const p = st.p2.team[parseInt(c.substring(7)) - 1];
				return JSON.stringify({choice: 'switch', uuid: p ? p.uuid : '', ms: Date.now() - t0});
			}
			if (c.startsWith('move ')) {
				const n = parseInt(c.substring(5));
				const act = st.p2.active && st.p2.active[0];
				const mv = act && act.moves[n - 1];
				return JSON.stringify({choice: 'move', move: mv ? mv.id : '', slot: n, mega: c.endsWith(' mega'), ms: Date.now() - t0});
			}
			return JSON.stringify({choice: 'none', why: c});
		} finally {
			PB.close(id);
		}
	}

	// The numbers behind a position (see PB.matchups), for callers that decide themselves.
	function numbers(posJson) {
		const t0 = Date.now();
		const id = 'num' + (cloneN++);
		try {
			PB.position(id, posJson, '5,6,7,8');
			const m = JSON.parse(PB.matchups(id));
			m.ms = Date.now() - t0;
			return JSON.stringify(m);
		} catch (e) {
			return JSON.stringify({error: String(e && e.message || e)});
		} finally {
			try { PB.close(id); } catch (e) { /* never made */ }
		}
	}

	globalThis.PBAI = {decide, simStart, simTurn, simStop, quick, fixed, scenStart, scenTurn, scenBegin, scenVerify, scenStop, scenFromReplay, scenKeep, advise, numbers};
})();
