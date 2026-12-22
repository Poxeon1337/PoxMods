// PoxBattle host: runs inside a Graal JS context next to Cobblemon's own Showdown files (loaded at runtime from the
// Cobblemon jar, nothing of Showdown is shipped with PoxBattle). Java calls the functions on globalThis.PB.
// All exchanged values are strings (JSON or Showdown team text), so the Java side needs no Graal types beyond Value.
(function () {
	'use strict';
	const {Battle} = require('./sim/battle');
	const {Teams} = require('./sim/teams');
	const {Dex} = require('./sim/dex');
	const {State} = require('./sim/state');
	const {PRNG} = require('./sim/prng');
	const Cobblemon = require('./sim/cobblemon/cobblemon').Cobblemon;
	// Mega Stones of forms ("Delta Lopunnite" for Lopunny-Delta): Cobblemon's engine compares the stone's Pokemon with
	// the base species ("Lopunny"), so such a Pokemon could never Mega Evolve here, and Lopunny-Delta would have
	// Mega Evolved with the plain Lopunnite. The stone decides, by the exact name, as on the Delta server.
	try {
		const {BattleActions} = require('./sim/battle-actions');
		const megaBefore = BattleActions.prototype.canMegaEvo;
		BattleActions.prototype.canMegaEvo = function (pokemon) {
			const item = pokemon.getItem(), sp = pokemon.baseSpecies;
			if (item && item.megaStone && item.megaEvolves) return item.megaEvolves === sp.name && item.megaStone !== sp.name ? item.megaStone : null;
			return megaBefore.call(this, pokemon);
		};
	} catch (e) { /* an engine built differently: its own rule stays */ }
	const toID = Dex.toID;

	const battles = new Map();
	const formats = new Map();
	const report = {species: 0, moves: 0, abilities: 0, items: 0, effects: 0, patched: [], missing: [], needsCode: [], real: 0, broken: {}};
	const fresh = {move: {}, ability: {}, heldItem: {}};
	// Delta-only entries that came with their battle code from Delta Showdown's source ("type:id")
	const real = new Set();

	function D() { return Dex.mod('cobblemon'); }

	// --- data -------------------------------------------------------------------------------------------------

	// Evaluates a Showdown client data file ("exports.BattleMovedex = {...}") and returns the exported object.
	function evalExports(code) {
		const exports = {};
		const fn = new Function('exports', 'module', 'Dex', 'toID', code);
		fn(exports, {exports: exports}, Dex, toID);
		const keys = Object.keys(exports);
		return keys.length ? exports[keys[0]] : {};
	}

	// Copies data fields over a base entry, but never replaces code of the base entry (client data files have no
	// code; a "basePowerCallback: true" there only says that the server has one). Nested objects (condition,
	// secondary, self ...) are merged the same way, so their event handlers stay.
	function merge(base, data) {
		const out = Object.assign({}, base || {});
		for (const k of Object.keys(data)) {
			const v = data[k], b = base ? base[k] : undefined;
			if (typeof b === 'function') continue;
			if (v === true && /Callback$|^on[A-Z]/.test(k)) continue;
			if (b && v && typeof b === 'object' && typeof v === 'object' && !Array.isArray(b) && !Array.isArray(v)) out[k] = merge(b, v);
			else out[k] = v;
		}
		return out;
	}

	const IGNORE = new Set(['desc', 'shortDesc', 'isNonstandard', 'tier', 'doublesTier', 'natDexTier', 'gen', 'contestType', 'num',
		'spritenum', 'color', 'eggGroups', 'heightm', 'weightkg', 'genderRatio', 'gender', 'evos', 'prevo', 'evoLevel', 'evoType',
		'evoItem', 'evoCondition', 'canHatch', 'otherFormes', 'formeOrder', 'cosmeticFormes', 'rating', 'flags', 'zMove', 'maxMove',
		'fling', 'itemUser', 'isPokeball', 'cannotDynamax', 'unreleasedHidden', 'maleOnlyHidden']);

	// true when the Delta entry changes something that matters in battle compared to Cobblemon's own entry
	function differs(base, data) {
		for (const k of Object.keys(data)) {
			if (IGNORE.has(k)) continue;
			const v = data[k], b = base[k];
			if (typeof b === 'function' || v === true && /Callback$|^on[A-Z]/.test(k)) continue;
			if (JSON.stringify(v) !== JSON.stringify(b)) return true;
		}
		return false;
	}

	// Newer Showdown data writes some fields differently than Cobblemon's (older) Showdown expects.
	function normalize(type, data) {
		if (type === 'heldItem' && data.megaStone && typeof data.megaStone === 'object') {
			// {"Garchomp": "Garchomp-Mega"} -> megaStone "Garchomp-Mega", megaEvolves "Garchomp"
			const keys = Object.keys(data.megaStone);
			if (keys.length) data = Object.assign({}, data, {megaEvolves: keys[0], megaStone: data.megaStone[keys[0]]});
		}
		return data;
	}

	function hasCode(o) {
		for (const k of Object.keys(o)) {
			const v = o[k];
			if (typeof v === 'function' || (v && typeof v === 'object' && !Array.isArray(v) && hasCode(v))) return true;
		}
		return false;
	}

	// Battle code that came with a data file runs behind a guard: it was written for a newer Showdown than
	// Cobblemon's, so a handler that fails does nothing (and is noted in the report) instead of ending the battle.
	function guarded(key, o) {
		const out = Array.isArray(o) ? [] : {};
		for (const k of Object.keys(o)) {
			const v = o[k];
			if (typeof v === 'function') {
				out[k] = function () {
					try { return v.apply(this, arguments); }
					catch (e) { if (!report.broken[key]) report.broken[key] = k + ': ' + e; return undefined; }
				};
			} else if (v && typeof v === 'object') out[k] = guarded(key, v);
			else out[k] = v;
		}
		return out;
	}

	// The same entry without any code (for an own rebuilt effect to start from).
	function codeless(o) {
		const out = {};
		for (const k of Object.keys(o)) {
			const v = o[k];
			if (typeof v === 'function') continue;
			if (v && typeof v === 'object' && !Array.isArray(v)) { if (k === 'condition' && hasCode(v)) continue; out[k] = codeless(v); }
			else out[k] = v;
		}
		return out;
	}

	function register(type, entries, baseTable) {
		const reg = Cobblemon.getRegistry(type);
		let n = 0;
		for (const [id, raw] of Object.entries(entries)) {
			if (!raw || typeof raw !== 'object') continue;
			let data = normalize(type, raw);
			const base = baseTable ? baseTable[id] : null;
			if (!base && fresh[type]) {
				fresh[type][id] = data;
				if (hasCode(data)) { real.add(type + ':' + id); report.real++; data = guarded(type + ':' + id, data); }
			}
			if (base && !differs(base, data)) continue;
			try { reg.register(merge(base, data), toID(id)); n++; } catch (e) { report.missing.push(type + ':' + id + ' ' + e); }
		}
		reg.invalidate();
		return n;
	}

	// sources: JSON {pokedex, moves, abilities, items} with the text of each data file (any may be missing).
	function loadData(sourcesJson) {
		const src = JSON.parse(sourcesJson);
		const base = Dex.data;
		if (src.pokedex) {
			const dex = evalExports(src.pokedex);
			// Bond forms: the data has "<name>-Bond" as a Pokemon of its own that only carries the Bond ability. In the
			// game the ability is one more ability of the normal Pokemon, so it is added there ("S", like Greninja's).
			for (const id of Object.keys(dex)) {
				const s = dex[id];
				if (!s || s.forme !== 'Bond' || !s.baseSpecies || !s.abilities || !s.abilities[0]) continue;
				const b = dex[toID(s.baseSpecies)];
				if (b && b.abilities && !b.abilities.S) b.abilities = Object.assign({}, b.abilities, {S: s.abilities[0]});
			}
			report.species = register('species', dex, base.Pokedex);
		}
		if (src.moves) report.moves = register('move', evalExports(src.moves), base.Moves);
		if (src.abilities) report.abilities = register('ability', evalExports(src.abilities), base.Abilities);
		if (src.items) report.items = register('heldItem', evalExports(src.items), base.Items);
		if (src.learnsets) globalThis.PB_LEARNSETS = evalExports(src.learnsets);
		learnIndex = null;
		return JSON.stringify(report);
	}

	// Own effect code for Delta moves / abilities / items whose logic only exists on the Delta server.
	// code: "({ moves: {...}, abilities: {...}, items: {...} })" - entries are merged over the registered data.
	function loadEffects(code) {
		const fx = eval(code);
		const kinds = [['moves', 'move'], ['abilities', 'ability'], ['items', 'heldItem']];
		for (const [key, type] of kinds) {
			const reg = Cobblemon.getRegistry(type);
			const table = fx[key] || {};
			for (const [id, effect] of Object.entries(table)) {
				// an own rebuilt effect replaces the code that came with the data, never mixes with it
				const cur = real.has(type + ':' + id) ? codeless(fresh[type][id]) : reg.get(id) || D()[key === 'items' ? 'items' : key].get(id);
				real.delete(type + ':' + id);
				const data = Object.assign({}, cur || {}, effect);
				reg.register(data, id);
				report.effects++;
				report.patched.push(type + ':' + id);
			}
			reg.invalidate();
		}
		// Delta-only entries whose effect is code on the Delta server and that have no rebuilt effect here
		const has = (o, keys) => keys.some(k => o[k] !== undefined);
		const patched = new Set(report.patched);
		for (const [id, m] of Object.entries(fresh.move)) {
			if (real.has('move:' + id)) continue;
			const plain = has(m, ['secondary', 'secondaries', 'drain', 'recoil', 'boosts', 'self', 'status', 'volatileStatus',
				'multihit', 'heal', 'sideCondition', 'weather', 'terrain', 'pseudoWeather', 'selfSwitch', 'forceSwitch', 'selfBoost', 'ohko', 'damage']);
			const code = m.basePowerCallback === true || m.condition || Object.keys(m).some(k => /^on[A-Z]|Callback$/.test(k));
			if ((code || (!plain && m.category === 'Status')) && !patched.has('move:' + id)) report.needsCode.push(id);
		}
		for (const id of Object.keys(fresh.ability)) if (!patched.has('ability:' + id) && !real.has('ability:' + id)) report.needsCode.push(id);
		for (const [id, it] of Object.entries(fresh.heldItem)) {
			if (it.megaStone || it.zMove || it.isPokeball || it.isGem || it.naturalGift && !it.onEat) continue;
			if (!patched.has('heldItem:' + id) && !real.has('heldItem:' + id)) report.needsCode.push(id);
		}
		report.real = real.size;
		return JSON.stringify(report);
	}

	/** What the battle code that came with the data did wrong so far: {"ability:xyz": "onStart: TypeError ..."}. */
	function brokenCode() { return JSON.stringify(report.broken); }

	// The type chart of the loaded data: {types: [names], chart: {Defender: {Attacker: multiplier}}} (0, 0.5, 1, 2).
	function typeChart() {
		const types = D().types.all().filter(t => t.exists && !t.isNonstandard && t.name !== 'Stellar' && t.name !== '???');
		const mult = [1, 2, 0.5, 0];
		const chart = {};
		for (const def of types) {
			chart[def.name] = {};
			for (const atk of types) chart[def.name][atk.name] = mult[def.damageTaken[atk.name] || 0];
		}
		return JSON.stringify({types: types.map(t => t.name), chart});
	}

	// --- lists for the team builder ----------------------------------------------------------------------------

	function speciesList() {
		// "Past" (not in Scarlet / Violet) and "Unobtainable" are normal Cobblemon Pokemon; only fan-made (CAP),
		// Pokestar and Let's Go extras stay out
		const OUT = ['CAP', 'Pokestar', 'LGPE', 'Future'];
		// (Pokestar props come with a negative number in the Delta data, so they are also left out by name)
		return JSON.stringify(D().species.all().filter(s => s.isNonstandard !== 'CAP' && s.isNonstandard !== 'Pokestar' && !/^Pokestar/.test(s.name) && (s.exists && !OUT.includes(s.isNonstandard) || s.num < 0 || /Delta|Ultra|ATOM|Omega|Gamma/.test(s.forme || '')))
			.map(s => ({id: s.id, name: s.name, types: s.types, stats: Object.fromEntries(Object.entries(s.baseStats).map(([k, v]) => [k, Math.round(v)])), abilities: s.abilities, forme: s.forme || '',
				base: s.baseSpecies, num: s.num, req: s.requiredItem || s.requiredItems || null, battleOnly: s.battleOnly || null,
				weightkg: s.weightkg || 0, tags: s.tags || [], prevo: s.prevo || '', evos: s.evos || [], evo: evoText(s)})));
	}

	// How a Pokemon evolves from its earlier stage, short ("Lv 32", "use Fire Stone", "trade holding Metal Coat").
	function evoText(s) {
		if (!s.prevo) return '';
		const cond = s.evoCondition ? ' ' + s.evoCondition : '';
		switch (s.evoType) {
			case 'useItem': return 'use ' + (s.evoItem || 'an item') + cond;
			case 'trade': return 'trade' + (s.evoItem ? ' holding ' + s.evoItem : '') + cond;
			case 'levelFriendship': return 'level up with high friendship' + cond;
			case 'levelMove': return 'level up knowing ' + (s.evoMove || 'a move') + cond;
			case 'levelHold': return 'level up holding ' + (s.evoItem || 'an item') + cond;
			case 'levelExtra': return 'level up' + cond;
			case 'other': return s.evoCondition || 'special';
			default: return s.evoLevel ? 'Lv ' + s.evoLevel + cond : 'level up' + cond;
		}
	}

	// Pokemon that learn a move (MoveDex): [{name, how}], how = the most recent way ("Lv 32", "TM", "Egg", "Tutor" ...),
	// "via <prevo>" when only an earlier stage learns it. The reverse index is built once per data load.
	let learnIndex = null;
	function learners(moveId) {
		if (!learnIndex) {
			learnIndex = {};
			const ls = globalThis.PB_LEARNSETS || {};
			const OUT = ['CAP', 'Pokestar', 'LGPE', 'Future'];
			for (const sp of D().species.all()) {
				if (sp.isNonstandard === 'CAP' || sp.isNonstandard === 'Pokestar' || /^Pokestar/.test(sp.name)) continue;
				if (!(sp.exists && !OUT.includes(sp.isNonstandard) || sp.num < 0 || /Delta|Ultra|ATOM|Omega|Gamma/.test(sp.forme || ''))) continue;
				const found = {};
				let s = sp, first = true;
				const seen = new Set();
				while (s && s.exists && !seen.has(s.id)) {
					seen.add(s.id);
					for (const id of [s.id, toID(s.baseSpecies), toID(s.changesFrom || '')]) {
						const e = ls[id] && ls[id].learnset;
						if (!e) continue;
						for (const m of Object.keys(e)) {
							if (found[m] && found[m].own) continue;
							found[m] = {codes: e[m], own: first, via: first ? '' : s.name};
						}
					}
					first = false;
					s = s.prevo ? D().species.get(s.prevo) : null;
				}
				for (const m of Object.keys(found)) (learnIndex[m] = learnIndex[m] || []).push({name: sp.name, how: howLearned(found[m])});
			}
		}
		return JSON.stringify(learnIndex[toID(moveId)] || []);
	}

	function howLearned(f) {
		const codes = (f.codes || []).slice().sort((a, b) => parseInt(b) - parseInt(a));
		const NAMES = {M: 'TM', T: 'Tutor', E: 'Egg', S: 'Event', R: 'Reminder', V: 'Transfer', D: 'Dream World'};
		const out = [];
		const top = codes.length ? parseInt(codes[0]) : 0;
		for (const c of codes) {
			if (parseInt(c) !== top) break;
			const k = c.replace(/^\d+/, '').charAt(0);
			const t = k === 'L' ? 'Lv ' + c.replace(/^\d+L/, '') : NAMES[k] || k;
			if (!out.includes(t)) out.push(t);
		}
		return out.join(', ') + (f.via ? ' (as ' + f.via + ')' : '');
	}

	function moveList() {
		return JSON.stringify(D().moves.all().filter(m => m.exists && !m.isZ && !m.isMax)
			.map(m => ({id: m.id, name: m.name, type: m.type, cat: m.category, basePower: m.basePower, acc: m.accuracy, pp: m.pp,
				pri: m.priority, desc: m.shortDesc || m.desc || ''})));
	}

	function abilityList() {
		return JSON.stringify(D().abilities.all().filter(a => a.exists).map(a => ({id: a.id, name: a.name, desc: a.shortDesc || a.desc || '',
			full: a.desc && a.desc !== a.shortDesc ? a.desc : ''})));
	}

	function itemList() {
		return JSON.stringify(D().items.all().filter(i => i.exists).map(i => ({id: i.id, name: i.name, desc: i.shortDesc || i.desc || '',
			mega: i.megaStone || null, from: i.megaEvolves || null, full: i.desc && i.desc !== i.shortDesc ? i.desc : '',
			zMove: typeof i.zMove === 'string' ? i.zMove : null, zFrom: i.zMoveFrom || null, users: i.itemUser || null})));
	}

	function learnset(speciesId) {
		const ls = globalThis.PB_LEARNSETS || {};
		const out = new Set();
		let s = D().species.get(speciesId);
		const seen = new Set();
		while (s && s.exists && !seen.has(s.id)) {
			seen.add(s.id);
			for (const id of [s.id, toID(s.baseSpecies), toID(s.changesFrom || '')]) {
				const e = ls[id] && ls[id].learnset;
				if (e) for (const m of Object.keys(e)) out.add(m);
			}
			s = s.prevo ? D().species.get(s.prevo) : null;
		}
		return JSON.stringify(Array.from(out));
	}

	// --- teams ---------------------------------------------------------------------------------------------------

	// A team may name a form that only exists during a battle (picked in the Pokedex): the battle starts with the
	// Pokemon it comes from, as in the game. A Bond form becomes its Pokemon with the Bond ability (it changes when
	// the ability's condition is met), a Mega its Pokemon holding the Mega Stone (it Mega Evolves with its first move).
	function startForm(p) {
		const sp = D().species.get(p.species);
		if (!sp || !sp.exists) return;
		const first = x => Array.isArray(x) ? x[0] : x;
		const own = (species, ability) => Object.values(species.abilities || {}).some(a => toID(a) === toID(ability));
		const bondOf = species => { const a = Object.values(species.abilities || {}); return a.length === 1 && / Bond$/.test(a[0]) && !/^(Battle|Parental) Bond$/.test(a[0]) ? a[0] : ''; };
		if (sp.battleOnly && bondOf(sp) && !/Ash/.test(sp.forme || '')) {
			const from = D().species.get(first(sp.battleOnly));
			if (from.exists) { p.species = from.name; p.ability = bondOf(sp); if (toID(p.name) === sp.id || !p.name) p.name = from.name; }
			return;
		}
		if (/-Bond$/.test(sp.name) && bondOf(sp)) { p.ability = bondOf(sp); return; }   // the Pokemon a Bond form comes from has only that ability
		const stone = sp.requiredItem && D().items.get(sp.requiredItem);
		if (sp.isMega && stone && stone.exists) {
			const from = D().species.get((stone.megaStone === sp.name && stone.megaEvolves) || first(sp.battleOnly) || sp.changesFrom || sp.baseSpecies);
			if (from.exists && from.id !== sp.id) {
				p.species = from.name; p.item = stone.name;
				if (toID(p.name) === sp.id || !p.name) p.name = from.name;
				if (!own(from, p.ability)) p.ability = from.abilities['0'] || '';
			}
			return;
		}
		if (!p.ability && sp.abilities && sp.abilities['0']) p.ability = sp.abilities['0'];
	}

	// Showdown team text -> sets ready for Cobblemon's Showdown (needs uuid and PP info per move).
	function prepTeam(text, level) {
		const sets = Teams.import(text) || [];
		let n = 0;
		for (const p of sets) {
			startForm(p);
			p.uuid = 'pb' + (n++) + '-' + Math.floor(Math.random() * 1e9);
			if (level) p.level = level; else if (!p.level) p.level = 100;
			p.movesInfo = p.moves.map(m => {
				const mv = D().moves.get(m);
				const pp = mv.exists ? (mv.noPPBoosts ? mv.pp : Math.floor(mv.pp * 8 / 5)) : 5;
				return {pp: pp, maxPp: pp};
			});
		}
		return sets;
	}

	function exportTeam(json) { return Teams.export(JSON.parse(json)); }
	function importTeam(text) { return JSON.stringify(Teams.import(text) || []); }

	// Stats of one set as the battle would compute them (for the team builder's stat column).
	function calcStats(setJson, level) {
		const set = JSON.parse(setJson);
		const sp = D().species.get(set.species);
		if (!sp.exists) return '{}';
		const nature = D().natures.get(set.nature || 'Serious');
		const out = {};
		for (const st of ['hp', 'atk', 'def', 'spa', 'spd', 'spe']) {
			const b = sp.baseStats[st], iv = (set.ivs && set.ivs[st] != null) ? set.ivs[st] : 31, ev = (set.evs && set.evs[st]) || 0;
			const lv = level || set.level || 100;
			if (st === 'hp') out[st] = sp.baseStats.hp === 1 ? 1 : Math.floor((2 * b + iv + Math.floor(ev / 4)) * lv / 100) + lv + 10;
			else {
				let v = Math.floor((2 * b + iv + Math.floor(ev / 4)) * lv / 100) + 5;
				if (nature.plus === st) v = Math.floor(v * 1.1);
				if (nature.minus === st) v = Math.floor(v * 0.9);
				out[st] = v;
			}
		}
		return JSON.stringify(out);
	}

	// --- formats -------------------------------------------------------------------------------------------------

	// rules JSON: {name, level, ruleset: [...], banlist: [...], tera: bool, mega: bool, z: "none"|"signature"|"all", preview: bool}
	function defineFormat(rulesJson) {
		const r = JSON.parse(rulesJson);
		const base = Dex.formats.get('cobblemonsingles', true);
		const ruleset = (r.ruleset || []).slice();
		if (r.preview) ruleset.push('Team Preview');
		if (!r.tera) ruleset.push('Terastal Clause');
		if (!r.mega) ruleset.push('Mega Rayquaza Clause');
		const banlist = (r.banlist || []).slice();
		if (!r.mega) banlist.push('Mega');
		const fmt = Object.assign({}, base, {name: 'PoxBattle ' + r.name, mod: 'cobblemon', gameType: 'singles',
			ruleset: ruleset, banlist: banlist, debug: undefined});
		formats.set(r.name, {format: fmt, rules: r});
		return r.name;
	}

	// --- battles -------------------------------------------------------------------------------------------------

	function wrap(id, battle, meta) {
		battles.set(id, {battle: battle, meta: meta, read: 0});
		return id;
	}

	function start(id, formatName, p1Name, p1Team, p2Name, p2Team, seedStr) {
		const f = formats.get(formatName);
		const level = f && f.rules.level ? f.rules.level : null;
		const opts = {format: f ? f.format : Dex.formats.get('cobblemonsingles', true)};
		if (seedStr) opts.seed = seedStr.split(',').map(Number);
		const b = new Battle(opts);
		b.setPlayer('p1', {name: p1Name, team: prepTeam(p1Team, level)});
		b.setPlayer('p2', {name: p2Name, team: prepTeam(p2Team, level)});
		return wrap(id, b, {level: level});
	}

	function get(id) { const e = battles.get(id); if (!e) throw new Error('no battle ' + id); return e; }

	// Returns the new log lines since the last call (player view: split lines resolved for p1).
	function readLog(id) {
		const e = get(id);
		const lines = e.battle.log;
		const out = [];
		for (let i = e.read; i < lines.length; i++) {
			const l = lines[i];
			if (l.startsWith('|split|')) {
				const side = l.substring(7);
				out.push(side === 'p1' ? lines[i + 1] : lines[i + 2]);
				i += 2;
				continue;
			}
			out.push(l);
		}
		e.read = lines.length;
		return out.join('\n');
	}

	function request(id, side) {
		const b = get(id).battle;
		const s = b[side];
		return JSON.stringify(s.activeRequest || null);
	}

	function choose(id, side, choice) {
		const b = get(id).battle;
		const ok = b.choose(side, choice);
		return ok ? '' : (b[side].choice.error || 'invalid choice');
	}

	function ended(id) { const b = get(id).battle; return b.ended ? (b.winner || 'tie') : ''; }

	function forfeit(id, side) { get(id).battle.forceWin(side === 'p1' ? 'p2' : 'p1'); return ''; }

	function close(id) { battles.delete(id); return ''; }

	// Public state for the UI (both sides as the battle knows them; the screen decides what to show).
	function state(id) {
		const b = get(id).battle;
		const side = s => ({
			name: s.name,
			active: s.active.map(p => p ? mon(p, s.id) : null),
			team: s.pokemon.map(p => mon(p, s.id)),
			conditions: Object.keys(s.sideConditions).map(k => ({id: k, layers: s.sideConditions[k].layers || 1}))
		});
		const mon = (p, sid) => ({
			uuid: p.set.uuid, species: p.species.name, baseSpecies: p.species.baseSpecies, level: p.level, gender: p.gender,
			hp: p.hp, maxhp: p.maxhp, status: p.status, fainted: p.fainted, active: p.isActive,
			boosts: p.boosts, item: p.item, ability: p.ability, types: p.getTypes(), revealed: p.isActive || !!p.previouslySwitchedIn || p.fainted,
			moves: p.moveSlots.map(m => ({id: m.id, name: m.move, pp: m.pp, maxpp: m.maxpp, used: !!m.used})),
			canMega: !!(p.canMegaEvo), terastallized: p.terastallized || '',
			bars: (p.side.sideConditions.poxrules && p.side.sideConditions.poxrules.bars && p.side.sideConditions.poxrules.bars[p.set.uuid]) || 1,
			// what the battle has shown (the screen shows only this for the opponent), and the speed it acts with now
			known: revealedOf(b, sid, p.set.uuid), speed: p.isActive && !p.fainted ? p.getActionSpeed() : p.storedStats.spe,
			volatiles: Object.keys(p.volatiles)
		});
		return JSON.stringify({
			turn: b.turn, weather: b.field.weather, weatherTurns: b.field.weatherState.duration || 0,
			terrain: b.field.terrain, pseudo: Object.keys(b.field.pseudoWeather),
			p1: side(b.p1), p2: side(b.p2), ended: b.ended, winner: b.winner || ''
		});
	}

	// --- a battle built from a described position (for advice on a battle played elsewhere) ----------------------

	// posJson: {mine: {team: [mon...], conditions: [{id, layers}]}, foe: {...}, weather, terrain, request: {moves:
	// [{id, pp, disabled}], canMega}}. mon: {uuid, species, level, gender, nature, ability, item, moves: [...],
	// evs / ivs: {hp, atk, def, spa, spd, spe}, hp: 0..1, status, boosts: {atk: 1 ...}, active, fainted, movesMade}.
	// The battle gets the foe as p1 and "mine" as p2, the active Pokemon first, and is put into that state: HP,
	// status, stat stages, side conditions, weather; the PP and blocked moves of the request. Returns the id.
	// House rules of a server that the engine has no data for (a passive that makes one Pokemon's moves of a type
	// stronger ...): one side condition per side carries them, so they stay through switches and copies of the battle.
	// rule: {who: uuid | species id | '' for the whole side, type: 'Normal', flag: 'bite', move: 'explosion',
	//        power: 1.5}  (type / flag / move: which moves; all given ones must fit)
	//       {who, stat: 'atk' | 'def' | 'spa' | 'spd' | 'spe', mult: 1.5}
	function houseRules() {
		const C = D().data.Conditions;
		if (C.poxrules) return;
		const fits = (r, p) => !r.who || r.who === p.set.uuid || toID(r.who) === p.species.id || toID(r.who) === toID(p.baseSpecies.name) || toID(r.who) === toID(p.name);
		const stat = key => function (value, pokemon) {
			let v = value;
			for (const r of (this.effectState.rules || [])) if (r.stat === key && r.mult > 0 && fits(r, pokemon)) v = this.modify(v, r.mult);
			return v;
		};
		C.poxrules = {
			name: 'poxrules',
			onBasePowerPriority: 2,
			onBasePower(basePower, attacker, defender, move) {
				let m = 1;
				for (const r of (this.effectState.rules || [])) {
					if (!(r.power > 0) || !fits(r, attacker)) continue;
					if (r.type && toID(r.type) !== toID(move.type)) continue;
					if (r.flag && !(move.flags && move.flags[r.flag])) continue;
					if (r.move && toID(r.move) !== move.id) continue;
					if (!r.type && !r.flag && !r.move && r.all !== true) continue;
					m *= r.power;
				}
				if (m !== 1) return this.chainModify(m);
			},
			onModifyAtk: stat('atk'), onModifyDef: stat('def'), onModifySpA: stat('spa'), onModifySpD: stat('spd'), onModifySpe: stat('spe'),
			// A Pokemon with more than one HP bar (bars: {uuid: bars left, the one in use counted}): a hit that would
			// knock it out leaves it at 1 HP and uses a bar up; at the end of that turn it is back at full HP.
			onDamagePriority: -40,
			onDamage(damage, target, source, effect) {
				const bars = this.effectState.bars, id = target.set && target.set.uuid;
				if (!bars || !(bars[id] > 1) || damage < target.hp) return;
				bars[id]--;
				(this.effectState.refill = this.effectState.refill || {})[id] = true;
				return target.hp - 1;
			},
			onSideResidualOrder: 29,
			onSideResidual(side) {
				const refill = this.effectState.refill;
				if (!refill) return;
				for (const p of side.active) {
					const id = p && p.set && p.set.uuid;
					if (!p || p.fainted || !refill[id]) continue;
					delete refill[id];
					p.heal(p.maxhp);
				}
			},
		};
	}

	function position(id, posJson, seedStr) {
		const pos = JSON.parse(posJson);
		const stats = o => { const r = {}; for (const k of ['hp', 'atk', 'def', 'spa', 'spd', 'spe']) r[k] = o && typeof o[k] === 'number' ? o[k] : undefined; return r; };
		const sets = side => {
			const team = ((pos[side] && pos[side].team) || []).slice();
			team.sort((a, b) => (b.active ? 1 : 0) - (a.active ? 1 : 0));
			return team.map((x, n) => {
				let sp = D().species.get(x.species);
				// a form the data has no entry for ("<name>busted", a look only the game knows): the longest known start of the name
				if (!sp.exists) {
					const sid = toID(x.species);
					for (let k = sid.length - 1; k >= 3 && !sp.exists; k--) sp = D().species.get(sid.substring(0, k));
					if (!sp.exists) throw new Error('unknown Pokemon ' + x.species);
				}
				const evs = stats(x.evs), ivs = stats(x.ivs);
				for (const k in evs) { if (evs[k] === undefined) evs[k] = 0; if (ivs[k] === undefined) ivs[k] = 31; }
				const moves = (x.moves || []).filter(m => D().moves.get(m).exists).slice(0, 4);
				const p = {name: x.name || (sp.exists ? sp.name : x.species), species: sp.exists ? sp.name : x.species, item: x.item || '',
					ability: x.ability || (sp.exists && sp.abilities ? sp.abilities['0'] : '') || '', moves: moves.length ? moves : ['struggle'],
					nature: x.nature || 'Serious', evs: evs, ivs: ivs, level: x.level || 100, gender: x.gender || '',
					uuid: x.uuid || ('pp' + side + n + '-' + Math.floor(Math.random() * 1e9))};
				if (typeof x.happiness === 'number') p.happiness = Math.max(0, Math.min(255, Math.round(x.happiness)));
				p.movesInfo = p.moves.map(m => { const mv = D().moves.get(m); const pp = mv.exists ? (mv.noPPBoosts ? mv.pp : Math.floor(mv.pp * 8 / 5)) : 5; return {pp: pp, maxPp: pp}; });
				x.uuid = p.uuid;
				return p;
			});
		};
		const opts = {format: Dex.formats.get('cobblemonsingles', true)};
		if (seedStr) opts.seed = seedStr.split(',').map(Number);
		const b = new Battle(opts);
		b.setPlayer('p1', {name: 'A', team: sets('foe')});
		b.setPlayer('p2', {name: 'B', team: sets('mine')});
		const put = (side, key) => {
			const info = pos[key] || {};
			for (const x of info.team || []) {
				const p = side.pokemon.find(q => q.set.uuid === x.uuid);
				if (!p) continue;
				if (x.fainted || x.hp === 0) {
					if (!p.isActive && !p.fainted) { p.hp = 0; p.fainted = true; p.status = 'fnt'; side.pokemonLeft--; }
					continue;
				}
				if (typeof x.hp === 'number') p.sethp(Math.max(1, Math.min(p.maxhp, Math.round(x.hp * p.maxhp))));
				if (x.status && p.status !== x.status) { p.status = ''; p.setStatus(x.status, null, null, true); }
				if (!x.status && p.status) p.cureStatus(true);
				if (p.isActive && typeof x.movesMade === 'number') p.activeMoveActions = Math.max(0, x.movesMade);
				if (p.isActive && x.boosts) { const bo = {}; for (const k of ['atk', 'def', 'spa', 'spd', 'spe', 'accuracy', 'evasion']) bo[k] = Math.max(-6, Math.min(6, x.boosts[k] || 0)); p.setBoost(bo); }
			}
			// the engine wants to know who set a condition: the other side's active one
			const setter = (side.foe && side.foe.active[0]) || side.active[0] || side.pokemon[0];
			for (const c of info.conditions || []) for (let i = 0; i < (c.layers || 1); i++) side.addSideCondition(c.id, setter);
			const bars = {};
			for (const x of info.team || []) if (x.bars > 1 && !x.fainted) bars[x.uuid] = x.bars;
			if (Array.isArray(info.rules) && info.rules.length || Object.keys(bars).length) {
				houseRules();
				side.addSideCondition('poxrules', setter);
				if (side.sideConditions.poxrules) {
					side.sideConditions.poxrules.rules = info.rules || [];
					side.sideConditions.poxrules.bars = bars;
				}
			}
		};
		put(b.p1, 'foe');
		put(b.p2, 'mine');
		// the engine wants a Pokemon that set the weather / terrain (it throws without one): the side's own active one
		const fieldSource = b.p2.active[0] || b.p1.active[0];
		if (pos.weather) b.field.setWeather(pos.weather, fieldSource);
		if (pos.terrain) b.field.setTerrain(pos.terrain, fieldSource);
		const req = pos.request || {};
		const act = b.p2.active[0];
		if (act && req.moves) for (const m of req.moves) {
			const slot = act.moveSlots.find(s => s.id === toID(m.id));
			if (!slot) continue;
			if (typeof m.pp === 'number') slot.pp = Math.min(slot.maxpp, m.pp);
			if (m.disabled) slot.pp = 0;
		}
		// the requests are made again so they show this state (PP, what is blocked)
		if (!b.ended && b.requestState === 'move') b.makeRequest('move');
		return wrap(id, b, {});
	}

	// The numbers of a position made with position(): every Pokemon of "mine" that can still fight against the
	// opponent's active one - what its moves do (the engine's own 16 damage rolls, in percent of the target's full HP),
	// what the opponent's moves do to it, and who moves first.
	function matchups(id) {
		const b = get(id).battle;
		const foe = b.p1.active[0];
		const out = {foe: null, mine: []};
		if (!foe || foe.fainted) return JSON.stringify(out);
		const speed = p => { try { return p.getActionSpeed(); } catch (e) { return p.getStat('spe'); } };
		out.foe = {uuid: foe.set.uuid, species: foe.species.id, hp: foe.hp, maxhp: foe.maxhp, speed: speed(foe), status: foe.status || '',
			types: foe.getTypes(), ability: foe.ability, item: foe.item};
		const pack = (list, atk, def) => list.map(e => {
			const mv = b.dex.moves.get(e.id);
			const r = {id: e.id, status: !!e.status, immune: !!e.immune, acc: e.acc === 'always' ? 100 : (typeof e.acc === 'number' ? e.acc : 100),
				priority: mv.priority || 0, type: mv.type, category: mv.category, eff: e.eff || 0};
			if (e.rolls && e.rolls.length && !e.immune) {
				r.min = Math.round(e.min * 1000 / def.maxhp) / 10; r.max = Math.round(e.max * 1000 / def.maxhp) / 10;
				r.avg = Math.round(e.rolls.reduce((x, y) => x + y, 0) * 1000 / e.rolls.length / def.maxhp) / 10;
				const left = def.hp; r.ko = Math.round(e.rolls.filter(x => x >= left).length * 100 / e.rolls.length);
			} else { r.min = r.max = r.avg = 0; r.ko = 0; }
			if (mv.recoil || mv.mindBlownRecoil || mv.struggleRecoil) r.recoil = true;
			if (mv.drain) r.drain = true;
			if (mv.flags && mv.flags.charge) r.charge = true;
			if (mv.flags && mv.flags.recharge || mv.self && mv.self.volatileStatus === 'mustrecharge') r.recharge = true;
			if (mv.selfdestruct) r.selfKo = true;
			if (mv.self && mv.self.boosts && Object.values(mv.self.boosts).some(x => x < 0)) r.selfDrop = true;
			// what the move surely does to its user's own stat stages, and what it costs or gives back (share of the damage)
			const own = mv.self && mv.self.boosts || mv.selfBoost && mv.selfBoost.boosts || mv.secondary && mv.secondary.chance >= 100 && mv.secondary.self && mv.secondary.self.boosts;
			if (own && mv.category !== 'Status') r.drops = own;
			if (Array.isArray(mv.recoil)) r.recoilShare = atk.hasAbility && (atk.hasAbility('rockhead') || atk.hasAbility('magicguard')) ? 0 : Math.round(mv.recoil[0] * 1000 / mv.recoil[1]) / 1000;
			if (Array.isArray(mv.drain)) r.drainShare = Math.round(mv.drain[0] * 1000 / mv.drain[1]) / 1000;
			if (mv.id === 'fakeout' || mv.id === 'firstimpression') r.firstTurn = true;
			if (mv.id === 'focuspunch' || mv.id === 'suckerpunch' || mv.id === 'thunderclap' || mv.id === 'upperhand') r.unsure = true;
			if (mv.volatileStatus === 'lockedmove' || mv.self && mv.self.volatileStatus === 'lockedmove') r.locks = true;
			if (mv.secondary && mv.secondary.volatileStatus === 'flinch' && mv.secondary.chance >= 100) r.flinch = true;
			return r;
		});
		for (const p of b.p2.pokemon) {
			if (p.fainted || p.hp <= 0) continue;
			const e = {uuid: p.set.uuid, species: p.species.id, active: !!p.isActive, hp: p.hp, maxhp: p.maxhp, speed: speed(p), status: p.status || '', types: p.getTypes()};
			try { e.moves = pack(moveDamage(b, p, foe, false), p, foe); } catch (err) { e.moves = []; e.error = String(err); }
			try { e.theirs = pack(moveDamage(b, foe, p, false), foe, p); } catch (err) { e.theirs = []; e.error = String(err); }
			out.mine.push(e);
		}
		return JSON.stringify(out);
	}

	// --- search support for the opponent's decisions ------------------------------------------------------------

	function snapshot(id) { return JSON.stringify(get(id).battle.toJSON()); }

	// Copies a battle (for look-ahead). The copy gets a new random seed so outcomes are sampled, not foreseen.
	function cloneFrom(snapshotJson, newId, seedStr) {
		const b = State.deserializeBattle(snapshotJson);
		// a copy never carries a choice already entered for this turn: whoever thinks on the copy (the trainer, the
		// damage calculator) must not see what the other side picked
		for (const side of b.sides) if (side.choice && side.choice.actions && side.choice.actions.length) side.clearChoice();
		if (seedStr) b.prng = new PRNG(seedStr.split(',').map(Number));
		// the log stays: it tells what the players have seen so far (revealed items / abilities)
		return wrap(newId, b, {});
	}

	// What the battle log has shown about one Pokemon so far: {item, ability} (names) - a player only knows these.
	function revealedOf(b, side, uuid) {
		const me = side + 'a: ' + uuid;
		const out = {item: null, ability: null};
		for (const l of b.log) {
			if (l.indexOf(uuid) < 0) continue;
			const parts = l.split('|');
			const kind = parts[1], who = parts[2] || '';
			const of = (l.match(/\[of\] ([^|]+)/) || [])[1];
			if ((kind === '-item' || kind === '-enditem') && who === me) out.item = parts[3];
			if (kind === '-ability' && who === me) out.ability = parts[3];
			const fi = l.match(/\[from\] item: ([^|]+)/), fa = l.match(/\[from\] ability: ([^|]+)/);
			const owner = of || who;
			if (fi && owner === me) out.item = fi[1];
			if (fa && owner === me) out.ability = fa[1];
		}
		return out;
	}

	// Replaces the hidden parts of one side in a copied battle with guessed sets (moves / item / ability / spread)
	// guesses JSON: {uuid: {moves: [...], item, ability, evs, ivs, nature}}
	function applyGuesses(id, side, guessesJson) {
		const b = get(id).battle;
		const g = JSON.parse(guessesJson);
		for (const p of b[side].pokemon) {
			const x = g[p.set.uuid];
			if (!x) continue;
			if (x.moves) {
				const keep = p.moveSlots.filter(m => x.keep && x.keep.includes(m.id));
				const add = x.moves.filter(m => !keep.some(k => k.id === toID(m))).slice(0, 4 - keep.length).map(m => {
					const mv = b.dex.moves.get(m); const pp = Math.floor(mv.pp * 8 / 5);
					return {move: mv.name, id: mv.id, pp: pp, maxpp: pp, target: mv.target, disabled: false, disabledSource: '', used: false};
				});
				p.baseMoveSlots = keep.concat(add);
				if (!p.transformed) p.moveSlots = p.baseMoveSlots.slice();
			}
			const known = revealedOf(b, side, p.set.uuid);
			if (x.item !== undefined && !known.item) p.setItem(x.item);
			if (x.ability && !known.ability) { p.baseAbility = toID(x.ability); p.ability = p.baseAbility; }
			if (x.evs || x.ivs || x.nature) {
				if (x.evs) p.set.evs = x.evs;
				if (x.ivs) p.set.ivs = x.ivs;
				if (x.nature) p.set.nature = x.nature;
				const hpFrac = p.hp / p.maxhp;
				p.baseStoredStats = p.species.baseStats ? b.spreadModify(p.species.baseStats, p.set) : p.baseStoredStats;
				p.storedStats = Object.assign({}, p.baseStoredStats); delete p.storedStats.hp;
				p.maxhp = p.baseStoredStats.hp; p.baseMaxhp = p.maxhp; p.hp = Math.max(p.fainted ? 0 : 1, Math.round(hpFrac * p.maxhp));
			}
		}
		return '';
	}

	// --- damage calculator -------------------------------------------------------------------------------------

	// Damage of every move of the active Pokemon of one side against the other's active one, with all 16 damage
	// rolls of the engine itself (on a copy; the opponent's hidden parts replaced by guesses first).
	// viewer: the player's side ('p1'); guesses: like applyGuesses for the other side; crit: critical hits.
	function calc(id, viewer, guessesJson, crit) {
		const src = get(id).battle;
		const other = viewer === 'p1' ? 'p2' : 'p1';
		const cid = '__calc';
		cloneFrom(JSON.stringify(src.toJSON()), cid, '1,2,3,4');
		const b = get(cid).battle;
		b.log = src.log.slice();
		try {
			if (guessesJson) applyGuesses(cid, other, guessesJson);
			const mine = b[viewer].active[0], theirs = b[other].active[0];
			const res = {mine: [], theirs: [], set: null};
			if (!mine || !theirs || mine.fainted || theirs.fainted) return JSON.stringify(res);
			const known = revealedOf(src, other, theirs.set.uuid);
			res.set = {species: theirs.species.name, item: b.dex.items.get(theirs.item).name || '', ability: b.dex.abilities.get(theirs.ability).name || '',
				itemKnown: !!known.item, abilityKnown: !!known.ability, nature: theirs.set.nature || '', evs: theirs.set.evs || {},
				moves: theirs.moveSlots.map(m => ({name: m.move, known: !!m.used}))};
			res.mine = moveDamage(b, mine, theirs, crit);
			res.theirs = moveDamage(b, theirs, mine, crit);
			return JSON.stringify(res);
		} finally {
			battles.delete(cid);
		}
	}

	function moveDamage(b, atk, def, crit) {
		const out = [];
		const realRandom = b.random;
		for (const slot of atk.moveSlots) {
			const e = {id: slot.id, name: slot.move, known: !!slot.used, rolls: [], hits: 1, status: false, immune: false};
			try {
				const move = b.dex.getActiveMove(slot.id);
				hitInfo(b, atk, def, move, e);
				if (move.category === 'Status') { e.status = true; out.push(e); continue; }
				let hits = move.multihit;
				if (Array.isArray(hits)) { e.hitsMin = hits[0]; e.hitsMax = hits[1]; hits = hits[0] === 2 && hits[1] === 5 ? 3 : hits[0]; }
				e.hits = hits || 1;
				for (let k = 15; k >= 0; k--) {
					const m = b.dex.getActiveMove(slot.id);
					m.willCrit = !!crit; m.hit = 1; m.totalDamage = 0;
					b.random = function () { return k; };
					let d = b.actions.getDamage(atk, def, m, true);
					if (d === undefined || d === false || d === null) { e.immune = true; break; }
					if (typeof d !== 'number') d = 0;
					e.rolls.push(d * e.hits);
				}
			} catch (err) {
				e.error = String(err);
			} finally {
				b.random = realRandom;
			}
			out.push(e);
		}
		const hp = def.hp, max = def.maxhp;
		for (const e of out) {
			if (!e.rolls.length) continue;
			e.min = Math.min.apply(null, e.rolls); e.max = Math.max.apply(null, e.rolls);
			e.minPct = Math.round(e.min * 1000 / max) / 10; e.maxPct = Math.round(e.max * 1000 / max) / 10;
			e.ko = koText(e.rolls, hp);
			e.hpLeft = hp; e.maxhp = max;
		}
		return out;
	}

	// What every move of atk does to def with a middle damage roll, weighed with its chance to hit (HP; 0 for
	// status moves and what def is immune to). One damage call per move: for quick play-outs.
	function midDamage(b, atk, def) {
		const out = [];
		const realRandom = b.random;
		for (const slot of atk.moveSlots) {
			let v = 0;
			try {
				const move = b.dex.getActiveMove(slot.id);
				const e = {};
				if (move.category !== 'Status') {
					hitInfo(b, atk, def, move, e);
					if (!e.immune) {
						move.hit = 1; move.totalDamage = 0;
						b.random = function () { return 8; };
						const d = b.actions.getDamage(atk, def, move, true);
						let hits = move.multihit;
						if (Array.isArray(hits)) hits = hits[0] === 2 && hits[1] === 5 ? 3 : hits[0];
						if (typeof d === 'number') v = d * (hits || 1) * (typeof e.acc === 'number' ? e.acc / 100 : 1);
					}
				}
			} catch (err) {
				v = 0;
			} finally {
				b.random = realRandom;
			}
			out.push(v);
		}
		return out;
	}

	const FIRST_TURN = {fakeout: 1, firstimpression: 1, matblock: 1};

	// The quick choice of a side: the move that does the most to the Pokemon in front of it (what is left of its HP
	// counts at most; a first-turn move only on the first turn, a flinching one before the rest), or - when it has
	// to send one in - the one with the best exchange. '' when the side has nothing to choose.
	function strongest(id, side) {
		const b = get(id).battle, s = b[side], o = b[side === 'p1' ? 'p2' : 'p1'];
		const r = s.activeRequest;
		if (!r || r.wait) return '';
		const d = o.active[0];
		if (r.forceSwitch) {
			let best = '', bestV = -1e9;
			s.pokemon.forEach((p, i) => {
				if (p.fainted || p.isActive) return;
				let v = p.hp / p.maxhp * 0.1;
				if (d && !d.fainted) {
					const out = Math.max.apply(null, midDamage(b, p, d).concat([0])), taken = Math.max.apply(null, midDamage(b, d, p).concat([0]));
					v += Math.min(1, out / d.hp) - 0.8 * Math.min(1, taken / p.hp) + (p.getStat('spe') > d.getStat('spe') ? 0.1 : 0);
				}
				if (v > bestV) { bestV = v; best = 'switch ' + (i + 1); }
			});
			return best || 'pass';
		}
		const a = s.active[0], act = r.active && r.active[0];
		if (!a || !act) return 'default';
		if (!d || d.fainted) return 'default';
		const dm = midDamage(b, a, d);
		let best = '', bestV = -1;
		act.moves.forEach((m, i) => {
			if (m.disabled) return;
			const mid = toID(m.id);
			let v = Math.min(dm[i] || 0, d.hp);
			if (FIRST_TURN[mid]) v = a.activeMoveActions > 0 ? 0 : (mid === 'fakeout' && v < d.hp && v > 0 ? d.hp * 0.999 : v);
			if (v > bestV) { bestV = v; best = 'move ' + (i + 1); }
		});
		return best || 'default';
	}

	// Type effectiveness (e.eff: -2..2 steps, e.immune) and the chance to hit (e.acc: percent, or 'always').
	function hitInfo(b, atk, def, move, e) {
		try {
			const m = b.dex.getActiveMove(move.id);
			let immune = ((m.category !== 'Status' || m.ignoreImmunity === false) && !def.runImmunity(m.type)) || b.runEvent('TryImmunity', def, atk, m) === false;
			if (!immune && m.target !== 'self') {
				// abilities like Levitate / Volt Absorb answer in TryHit; their side effects are undone right away
				const hp = def.hp, boosts = Object.assign({}, def.boosts), status = def.status, vols = new Set(Object.keys(def.volatiles));
				const r = b.runEvent('TryHit', def, atk, m);
				def.hp = hp; def.boosts = boosts; def.status = status;
				for (const v of Object.keys(def.volatiles)) if (!vols.has(v)) delete def.volatiles[v];
				if (r === null || r === false) immune = true;
			}
			if (immune) e.immune = true;
			if (m.category !== 'Status') {
				const typeMod = def.runEffectiveness(m);
				e.eff = b.clampIntRange(typeMod, -6, 6);
			}
			let acc = m.accuracy;
			if (acc === true || m.target === 'self' || m.alwaysHit) { e.acc = 'always'; return; }
			const table = [1, 4 / 3, 5 / 3, 2, 7 / 3, 8 / 3, 3];
			let stage = (atk.boosts.accuracy || 0) - (m.ignoreEvasion ? 0 : (def.boosts.evasion || 0));
			stage = Math.max(-6, Math.min(6, stage));
			acc = stage >= 0 ? acc * table[stage] : acc / table[-stage];
			acc = b.runEvent('ModifyAccuracy', def, atk, m, acc);
			if (acc === true) { e.acc = 'always'; return; }
			const a2 = b.runEvent('Accuracy', def, atk, m, acc);
			if (a2 === true) { e.acc = 'always'; return; }
			if (typeof a2 === 'number') acc = a2;
			e.acc = Math.max(0, Math.min(100, Math.round(acc)));
		} catch (err) {
			e.accError = String(err);
		}
	}

	// "guaranteed OHKO", "56% chance to OHKO", "2HKO", "possible 3HKO" ... against the current HP.
	function koText(rolls, hp) {
		if (hp <= 0) return '';
		for (let n = 1; n <= 8; n++) {
			const all = rolls.filter(r => r * n >= hp).length;
			const name = n === 1 ? 'OHKO' : n + 'HKO';
			if (all === rolls.length) return 'guaranteed ' + name;
			if (all > 0) return (n === 1 ? Math.round(all * 100 / rolls.length) + '% chance to ' : 'possible ') + name;
		}
		return '';
	}

	// Plays one turn with both choices on a copied battle; returns a compact evaluation input.
	function step(id, c1, c2) {
		const b = get(id).battle;
		const pick = (side, c) => {
			const r = b[side].activeRequest;
			if (!r || r.wait) return true;
			if (!c || c === 'default') { const l = JSON.parse(choices(id, side)); c = l.length ? l[0] : 'pass'; }
			return b.choose(side, c);
		};
		try {
			const ok1 = pick('p1', c1);
			const ok2 = b.ended ? true : pick('p2', c2);
			return ok1 && ok2 ? 'ok' : 'x';
		} catch (e) {
			if (typeof globalThis.__pbStepError === 'function') globalThis.__pbStepError(e);
			return 'x';
		}
	}

	// Legal choices of one side in its current request, e.g. ["move 1","move 2 mega","switch 3"].
	function choices(id, side) {
		const b = get(id).battle;
		const s = b[side];
		const r = s.activeRequest;
		const out = [];
		if (!r || r.wait) return JSON.stringify(out);
		if (r.teamPreview) {
			for (let i = 1; i <= s.pokemon.length; i++) out.push('team ' + i);
			return JSON.stringify(out);
		}
		const canSwitch = [];
		s.pokemon.forEach((p, i) => { if (!p.fainted && !p.isActive) canSwitch.push(i + 1); });
		if (r.forceSwitch) {
			for (const i of canSwitch) out.push('switch ' + i);
			return JSON.stringify(out.length ? out : ['pass']);
		}
		const a = r.active && r.active[0];
		if (a) {
			a.moves.forEach((m, i) => { if (!m.disabled) { out.push('move ' + (i + 1)); if (a.canMegaEvo) out.push('move ' + (i + 1) + ' mega'); } });
			if (!out.length) out.push('move 1');
			if (!a.trapped && !a.maybeTrapped) for (const i of canSwitch) out.push('switch ' + i);
		}
		return JSON.stringify(out);
	}

	// Numbers for the evaluation of a position from p2's view.
	function features(id) {
		const b = get(id).battle;
		const f = s => {
			let hp = 0, alive = 0, boosts = 0, status = 0;
			for (const p of s.pokemon) {
				if (p.fainted || p.hp <= 0) continue;
				alive++; hp += p.hp / p.maxhp;
				if (p.status) status++;
			}
			const a = s.active[0];
			if (a && !a.fainted) for (const k in a.boosts) boosts += a.boosts[k];
			const hazards = ['stealthrock', 'spikes', 'toxicspikes', 'stickyweb'].reduce((n, h) => n + (s.sideConditions[h] ? (s.sideConditions[h].layers || 1) : 0), 0);
			return {hp: hp, alive: alive, boosts: boosts, status: status, hazards: hazards};
		};
		return JSON.stringify({p1: f(b.p1), p2: f(b.p2), ended: b.ended, winner: b.winner || ''});
	}

	// --- team analysis (team builder) ----------------------------------------------------------------------------

	// Type matchups, speeds and the duel numbers against the most used Pokemon, for one team (no battle needed).
	// threatsText: Showdown text of the threats' common sets. Benched Pokemon ignore their ability / item in Showdown,
	// so every Pokemon counts as active while it is measured.
	function analyze(formatName, teamText, threatsText) {
		const f = formats.get(formatName);
		const level = f && f.rules.level ? f.rules.level : null;
		const opts = {format: f ? f.format : Dex.formats.get('cobblemonsingles', true), seed: [1, 2, 3, 4]};
		const mineSets = prepTeam(teamText, level);
		const threatSets = threatsText ? prepTeam(threatsText, level) : [];
		const types = D().types.names().filter(t => t !== 'Stellar' && t !== '???');
		const chunks = [];
		for (let i = 0; i < Math.max(1, threatSets.length); i += 6) chunks.push(threatSets.slice(i, i + 6));
		const out = {types: types, mine: [], threats: []};
		const asActive = (list, fn) => {
			const was = list.map(p => p.isActive);
			list.forEach(p => { p.isActive = true; });
			try { return fn(); } finally { list.forEach((p, i) => { p.isActive = was[i]; }); }
		};
		const speedOf = p => {
			let s = p.storedStats.spe;
			if (p.item === 'choicescarf') s = Math.floor(s * 1.5);
			return s;
		};
		chunks.forEach((chunk, ci) => {
			const b = new Battle(opts);
			b.setPlayer('p1', {name: 'A', team: JSON.parse(JSON.stringify(mineSets))});
			b.setPlayer('p2', {name: 'B', team: chunk.length ? JSON.parse(JSON.stringify(chunk)) : JSON.parse(JSON.stringify(mineSets.slice(0, 1)))});
			if (ci === 0) {
				const atk = b.p2.pokemon[0];
				for (const p of b.p1.pokemon) out.mine.push(asActive([p, atk], () => ({
					species: p.species.name, speed: p.storedStats.spe, scarf: p.item === 'choicescarf',
					types: p.getTypes(), ability: p.getAbility().name || '',
					vs: types.map(t => typeMultiplier(b, atk, p, t))
				})));
			}
			for (const t of (chunk.length ? b.p2.pokemon : [])) {
				const row = {species: t.species.name, speed: speedOf(t), types: t.getTypes(), item: b.dex.items.get(t.item).name || '', vs: []};
				for (const m of b.p1.pokemon) {
					row.vs.push(asActive([m, t], () => ({
						them: bestHit(b, t, m), me: bestHit(b, m, t),
						faster: speedOf(m) > speedOf(t) ? 1 : speedOf(m) < speedOf(t) ? -1 : 0
					})));
				}
				out.threats.push(row);
			}
		});
		return JSON.stringify(out);
	}

	// Damage multiplier of an attacking type on a Pokemon, with immunities from abilities and items (0, 0.25 ... 4).
	function typeMultiplier(b, atk, def, type) {
		const m = b.dex.getActiveMove('tackle');
		m.type = type; m.flags = {}; m.category = 'Physical';
		if (!def.runImmunity(type)) return 0;
		if (b.runEvent('TryImmunity', def, atk, m) === false) return 0;
		const hp = def.hp, boosts = Object.assign({}, def.boosts), status = def.status, vols = new Set(Object.keys(def.volatiles));
		const r = b.runEvent('TryHit', def, atk, m);
		def.hp = hp; def.boosts = boosts; def.status = status;
		for (const v of Object.keys(def.volatiles)) if (!vols.has(v)) delete def.volatiles[v];
		if (r === null || r === false) return 0;
		return Math.pow(2, b.clampIntRange(def.runEffectiveness(m), -6, 6));
	}

	// The strongest damaging move of atk against def at full HP: {move, min, max} in percent of def's HP (2 rolls only).
	function bestHit(b, atk, def) {
		const realRandom = b.random;
		let best = {move: '', min: 0, max: 0};
		for (const slot of atk.moveSlots) {
			try {
				const base = b.dex.moves.get(slot.id);
				if (!base.exists || base.category === 'Status') continue;
				let hits = base.multihit;
				if (Array.isArray(hits)) hits = hits[0] === 2 && hits[1] === 5 ? 3 : hits[0];
				hits = hits || 1;
				const r = [];
				for (const k of [0, 15]) {
					const m = b.dex.getActiveMove(slot.id);
					m.willCrit = false; m.hit = 1; m.totalDamage = 0;   // a fixed random number would otherwise roll a crit
					b.random = function () { return k; };
					let d = b.actions.getDamage(atk, def, m, true);
					if (typeof d !== 'number') d = 0;
					r.push(d * hits);
				}
				const min = Math.round(Math.min(r[0], r[1]) * 1000 / def.maxhp) / 10, max = Math.round(Math.max(r[0], r[1]) * 1000 / def.maxhp) / 10;
				if (max > best.max) best = {move: slot.move, min: min, max: max};
			} catch (err) {
				// a move the calculator cannot handle is left out
			} finally {
				b.random = realRandom;
			}
		}
		return best;
	}

	// Moves of one Pokemon with how it learns them (Pokedex "Moves" tab): [{id, how}], from the same index as learners.
	function learnsetHow(speciesId) {
		const sp = D().species.get(speciesId);
		const ls = globalThis.PB_LEARNSETS || {};
		const found = {};
		let s = sp, first = true;
		const seen = new Set();
		while (s && s.exists && !seen.has(s.id)) {
			seen.add(s.id);
			for (const id of [s.id, toID(s.baseSpecies), toID(s.changesFrom || '')]) {
				const e = ls[id] && ls[id].learnset;
				if (!e) continue;
				for (const m of Object.keys(e)) {
					if (found[m] && found[m].own) continue;
					found[m] = {codes: e[m], own: first, via: first ? '' : s.name};
				}
			}
			first = false;
			s = s.prevo ? D().species.get(s.prevo) : null;
		}
		return JSON.stringify(Object.keys(found).map(m => {
			const how = howLearned(found[m]);
			const o = {id: m, how};
			if (/^Egg/.test(how)) { const p = JSON.parse(eggParents(speciesId, m)); o.from = p.slice(0, 3).map(x => x.name); o.fromCount = p.length; }
			return o;
		}));
	}

	// The game's own learnsets (Cobblemon's species data as the server sent it: level-up, TM and egg moves), laid
	// over the calculator's data. They are stored as generation "10", so "how learned" shows them before anything else.
	// src: {speciesId: {L: {move: level}, M: [moves], E: [moves]}}
	function serverLearnsets(json) {
		const src = JSON.parse(json || '{}');
		const ls = globalThis.PB_LEARNSETS = globalThis.PB_LEARNSETS || {};
		let n = 0;
		for (const id of Object.keys(src)) {
			const sp = D().species.get(id);
			if (!sp.exists) continue;
			const e = ls[sp.id] = ls[sp.id] || {learnset: {}};
			e.learnset = e.learnset || {};
			for (const m of Object.keys(e.learnset)) {
				e.learnset[m] = e.learnset[m].filter(c => !/^10/.test(c));
				if (!e.learnset[m].length) delete e.learnset[m];
			}
			const add = (m, c) => { m = toID(m); if (!D().moves.get(m).exists) return; (e.learnset[m] = e.learnset[m] || []).unshift(c); };
			for (const m of Object.keys(src[id].L || {})) add(m, '10L' + src[id].L[m]);
			for (const m of src[id].M || []) add(m, '10M');
			for (const m of src[id].E || []) add(m, '10E');
			n++;
		}
		learnIndex = null;
		return String(n);
	}

	// Parents for an egg move: Pokemon that share an egg group with this Pokemon's line and know the move without
	// breeding themselves (level-up, TM, tutor). [{name, how}], level-up first.
	function eggParents(speciesId, moveId) {
		let s = D().species.get(speciesId), base = s;
		const family = new Set(), seen = new Set();
		while (s && s.exists && !seen.has(s.id)) { seen.add(s.id); family.add(s.id); base = s; s = s.prevo ? D().species.get(s.prevo) : null; }
		const groups = (D().species.get(speciesId).eggGroups || base.eggGroups || []).filter(g => g !== 'Undiscovered' && g !== 'Ditto');
		if (!groups.length) return '[]';
		const out = [];
		for (const l of JSON.parse(learners(moveId))) {
			const p = D().species.get(l.name);
			if (!p.exists || family.has(p.id) || p.battleOnly || /Mega|Gmax|Primal|Totem/.test(p.forme || '')) continue;
			if (/^Egg/.test(l.how) || p.gender === 'N' || !(p.eggGroups || []).some(g => groups.includes(g))) continue;
			out.push({name: p.name, how: l.how});
		}
		const rank = h => /^Lv/.test(h) ? 0 : /^TM/.test(h) ? 1 : 2;
		out.sort((a, b) => rank(a.how) - rank(b.how) || a.name.localeCompare(b.name));
		return JSON.stringify(out);
	}

	// Every Pokemon's learnable moves in one go ("id:move,move|id:..."), for checking sets against what can be learned.
	function allLearnsets() {
		const out = [];
		for (const sp of D().species.all()) {
			if (!sp.exists) continue;
			const l = JSON.parse(learnset(sp.id));
			if (l.length) out.push(sp.id + ':' + l.join(','));
		}
		return out.join('|');
	}

	function eggGroupsOf(speciesId) { return JSON.stringify(D().species.get(speciesId).eggGroups || []); }

	// Damage calculator: two sets (A and B) hit each other with every damaging move; all 16 rolls per move.
	// opts: {a: {boosts, status, hp}, b: {...}, weather, terrain, aSide: [conditions], bSide: [...], crit}
	function calcPair(formatName, aText, bText, optsJson) {
		const o = JSON.parse(optsJson || '{}');
		const f = formats.get(formatName);
		const level = f && f.rules.level ? f.rules.level : null;
		const opts = {format: f ? f.format : Dex.formats.get('cobblemonsingles', true), seed: [1, 2, 3, 4]};
		const b = new Battle(opts);
		b.setPlayer('p1', {name: 'A', team: prepTeam(aText, level)});
		b.setPlayer('p2', {name: 'B', team: prepTeam(bText, level)});
		const A = b.p1.pokemon[0], B = b.p2.pokemon[0];
		if (!A || !B) return JSON.stringify({error: 'missing Pokemon'});
		const prep = (p, side, c) => {
			c = c || {};
			p.isActive = true;
			side.active[0] = p;
			if (c.boosts) for (const k of Object.keys(c.boosts)) p.boosts[k] = Math.max(-6, Math.min(6, c.boosts[k] | 0));
			if (c.status) { p.status = c.status; p.statusState = {id: c.status, target: p}; }
			if (c.hp > 0 && c.hp < 100) p.hp = Math.max(1, Math.floor(p.maxhp * c.hp / 100));
		};
		prep(A, b.p1, o.a); prep(B, b.p2, o.b);
		try {
			if (o.weather) { b.field.weather = o.weather; b.field.weatherState = {id: o.weather, duration: 5}; }
			if (o.terrain) { b.field.terrain = o.terrain; b.field.terrainState = {id: o.terrain, duration: 5}; }
			for (const [side, list] of [[b.p1, o.aSide], [b.p2, o.bSide]])
				for (const c of (list || [])) side.sideConditions[c] = {id: c, target: side, duration: 5, layers: 1};
		} catch (err) { /* a field the engine does not take is left out */ }
		const out = {};
		for (const [key, atk, def] of [['a', A, B], ['b', B, A]]) {
			const res = {stats: Object.assign({hp: atk.maxhp}, atk.storedStats), hp: atk.hp, maxhp: atk.maxhp, moves: []};
			for (const slot of atk.moveSlots) {
				const base = b.dex.moves.get(slot.id);
				const row = {name: slot.move, type: base.type, cat: base.category, rolls: [], note: ''};
				if (!base.exists || base.category === 'Status') { res.moves.push(row); continue; }
				const realRandom = b.random;
				try {
					let hits = base.multihit;
					if (Array.isArray(hits)) hits = hits[0] === 2 && hits[1] === 5 ? (atk.hasItem('loadeddice') ? 4 : 3) : hits[0];
					hits = hits || 1;
					if (hits > 1) row.note = hits + ' hits';
					for (let k = 15; k >= 0; k--) {
						const m = b.dex.getActiveMove(slot.id);
						m.willCrit = !!o.crit; m.hit = 1; m.totalDamage = 0;
						b.random = function () { return k; };
						let d = b.actions.getDamage(atk, def, m, true);
						if (typeof d !== 'number') { if (d === false || d === null) row.note = 'no effect'; d = 0; }
						row.rolls.push(d * hits);
					}
					const e = b.clampIntRange(def.runEffectiveness(b.dex.getActiveMove(slot.id)), -6, 6);
					row.eff = def.runImmunity(base.type) ? Math.pow(2, e) : 0;
				} catch (err) {
					row.note = 'cannot calculate';
				} finally {
					b.random = realRandom;
				}
				res.moves.push(row);
			}
			res.targetHp = def.hp; res.targetMax = def.maxhp;
			out[key] = res;
		}
		return JSON.stringify(out);
	}

	globalThis.PB = {loadData, loadEffects, speciesList, moveList, abilityList, itemList, learnset, learners, calcStats,
		exportTeam, importTeam, defineFormat, start, readLog, request, choose, ended, forfeit, close, state,
		snapshot, cloneFrom, applyGuesses, step, choices, features, calc, analyze, learnsetHow, calcPair, typeChart,
		serverLearnsets, eggParents, eggGroupsOf, allLearnsets, brokenCode, position, matchups, strongest};
})();
