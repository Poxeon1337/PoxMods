// Effects of Cobblemon Delta moves, abilities and items, rebuilt for PoxBattle from their descriptions.
// The Delta server has the original code; the public data only carries numbers and texts, so everything here is
// our own reading of the description. Entries not listed here run with their data only and are marked in the UI.
// Evaluated with eval() by host.js (loadEffects): the result is merged over the registered Delta data.
({
	abilities: (function () {
		const pinch = (type) => ({
			onModifyAtkPriority: 5,
			onModifyAtk(atk, attacker, defender, move) {
				if (move.type === type && attacker.hp <= attacker.maxhp / 3) return this.chainModify(1.5);
			},
			onModifySpAPriority: 5,
			onModifySpA(spa, attacker, defender, move) {
				if (move.type === type && attacker.hp <= attacker.maxhp / 3) return this.chainModify(1.5);
			},
		});
		const typeChange = (from, to) => ({
			onModifyTypePriority: -1,
			onModifyType(move, pokemon) {
				const noModify = ['judgment', 'multiattack', 'naturalgift', 'revelationdance', 'technoblast', 'terrainpulse', 'weatherball'];
				if (move.type === from && !noModify.includes(move.id) && !(move.isZ && move.category !== 'Status') && !(move.name === 'Tera Blast' && pokemon.terastallized)) {
					move.type = to;
					move.typeChangerBoosted = this.effect;
				}
			},
			onBasePowerPriority: 23,
			onBasePower(basePower, pokemon, target, move) {
				if (move.typeChangerBoosted === this.effect) return this.chainModify([4915, 4096]);
			},
		});
		const onEntryDrop = (stat) => ({
			onStart(pokemon) {
				for (const target of pokemon.adjacentFoes()) {
					this.boost({[stat]: -1}, target, pokemon, null, true);
				}
			},
		});
		const onKo = (boosts) => ({
			onSourceAfterFaint(length, target, source, effect) {
				if (effect && effect.effectType === 'Move') this.boost(boosts, source);
			},
		});
		const faintedFoes = (pokemon) => pokemon.side.foe.pokemon.filter(p => p.fainted).length;
		const perFaintedFoe = {
			onBasePowerPriority: 21,
			onBasePower(basePower, attacker, defender, move) {
				const n = Math.min(5, faintedFoes(attacker));
				if (n) return this.chainModify([4096 + 410 * n, 4096]);
			},
		};
		const choiceLocked = (stat) => ({
			onStart(pokemon) { pokemon.abilityState.choiceLock = ''; },
			onBeforeMove(pokemon, target, move) {
				if (move.isZOrMaxPowered || move.id === 'struggle') return;
				if (pokemon.abilityState.choiceLock && pokemon.abilityState.choiceLock !== move.id) {
					this.addMove('move', pokemon, move.name);
					this.attrLastMove('[still]');
					this.debug('Disabled by its ability');
					this.add('-fail', pokemon);
					return false;
				}
			},
			onModifyMove(move, pokemon) {
				if (pokemon.abilityState.choiceLock || move.isZOrMaxPowered || move.id === 'struggle') return;
				pokemon.abilityState.choiceLock = move.id;
			},
			onDisableMove(pokemon) {
				if (!pokemon.abilityState.choiceLock) return;
				if (pokemon.volatiles['dynamax']) return;
				for (const moveSlot of pokemon.moveSlots) {
					if (moveSlot.id !== pokemon.abilityState.choiceLock) pokemon.disableMove(moveSlot.id, false, this.effectState.sourceEffect);
				}
			},
			onEnd(pokemon) { pokemon.abilityState.choiceLock = ''; },
			['onModify' + stat + 'Priority']: 1,
			['onModify' + stat](v, pokemon) {
				if (pokemon.volatiles['dynamax']) return;
				return this.chainModify(1.5);
			},
		});
		const immuneTo = (test, message) => ({
			onTryHitPriority: 1,
			onTryHit(target, source, move) {
				if (target !== source && test.call(this, move, source)) {
					this.add('-immune', target, '[from] ability: ' + message);
					return null;
				}
			},
		});
		const isBeam = (move) => !!(move.flags && move.flags.beam) || /beam/i.test(move.name);

		// Bond forms (Delta): the hidden ability of the normal Pokemon; when its condition is met in battle the Pokemon
		// becomes its Bond form for the rest of the battle. Conditions as the game's own Pokedex states them (owner,
		// 2026-11-30); the extra of the form's own move is Delta Showdown's reading.
		const bond = (base, form, name, text, make) => {
			const go = (battle, pokemon) => {
				if (!pokemon || !pokemon.hp || pokemon.transformed) return false;
				const id = pokemon.species.id;
				if (id !== base && id !== base + 'bond') return false;
				battle.add('-activate', pokemon, 'ability: ' + name);
				pokemon.formeChange(form, battle.effect, true);
				return true;
			};
			return Object.assign({name: name, flags: {}, rating: 4, shortDesc: text, desc: text}, make(go));
		};
		const bonds = {
			stratabond: bond('torterra', 'Torterra-Strata', 'Strata Bond', 'Switching in during a sandstorm turns this Pokemon into its Bond form.', go => ({
				onStart(pokemon) { if (this.field.isWeather('sandstorm')) go(this, pokemon); },
				onModifyMove(move, attacker) {
					if (move.id === 'earthquake' && attacker.species.name === 'Torterra-Strata' && !attacker.transformed) {
						if (!move.secondaries) move.secondaries = [];
						move.secondaries.push({chance: 20, boosts: {def: -1}});
					}
				},
			})),
			ampbond: bond('vikavolt', 'Vikavolt-Amp', 'Amp Bond', 'Switching in during Electric Terrain turns this Pokemon into its Bond form.', go => ({
				onStart(pokemon) { if (this.field.isTerrain('electricterrain')) go(this, pokemon); },
				onModifyMove(move, attacker) {
					if (move.id === 'zapcannon' && attacker.species.name === 'Vikavolt-Amp' && !attacker.transformed) { move.accuracy = 100; delete move.secondaries; delete move.secondary; }
				},
			})),
			coralbond: bond('kingdra', 'Kingdra-Coral', 'Coral Bond', 'Entering battle with at least two Water-type teammates in the party turns this Pokemon into its Bond form.', go => ({
				onStart(pokemon) {
					let water = 0;
					for (const ally of pokemon.side.pokemon) if (ally !== pokemon && ally.hasType('Water')) water++;
					if (water >= 2) go(this, pokemon);
				},
				onModifyMove(move, attacker) {
					if (move.id === 'hydropump' && attacker.species.name === 'Kingdra-Coral' && !attacker.transformed) { move.basePower = 120; move.accuracy = 100; }
				},
			})),
			cellbond: bond('reuniclus', 'Reuniclus-Cell', 'Cell Bond', 'Using Recover turns this Pokemon into its Bond form.', go => ({
				num: -138,
				onAfterMove(pokemon, target, move) { if (move.id === 'recover') go(this, pokemon); },
			})),
			crushbond: bond('crawdaunt', 'Crawdaunt-Crush', 'Crush Bond', 'Using Crabhammer turns this Pokemon into its Bond form.', go => ({
				onAfterMove(pokemon, target, move) { if (move.id === 'crabhammer') go(this, pokemon); },
				onModifyMove(move, attacker) {
					if (move.id === 'crabhammer' && attacker.species.name === 'Crawdaunt-Crush' && !attacker.transformed) {
						move.accuracy = 100;
						if (!move.secondaries) move.secondaries = [];
						move.secondaries.push({chance: 100, volatileStatus: 'healblock'});
					}
				},
			})),
			prowlbond: bond('luxray', 'Luxray-Prowl', 'Prowl Bond', 'An opponent switching out while this Pokemon is on the field turns it into its Bond form.', go => ({
				onFoeSwitchOut(pokemon) { go(this, this.effectState.target); },
				onModifyMove(move, attacker) {
					if (move.id === 'wildcharge' && attacker.species.name === 'Luxray-Prowl' && !attacker.transformed) { move.basePower = 85; delete move.recoil; }
				},
			})),
			fangbond: bond('gliscor', 'Gliscor-Fang', 'Fang Bond', 'Being poisoned turns this Pokemon into its Bond form.', go => ({
				onAfterSetStatus(status, target) {
					if ((status.id === 'psn' || status.id === 'tox') && go(this, target)) target.cureStatus();
				},
				onModifyMove(move, attacker) {
					if (move.id === 'poisonjab' && attacker.species.name === 'Gliscor-Fang' && !attacker.transformed) {
						move.basePower = 90;
						for (const secondary of move.secondaries || []) if (secondary.chance) secondary.chance = 50;
					}
				},
			})),
			machinabond: bond('tinkaton', 'Tinkaton-Machina', 'Machina Bond', 'Using up its held item turns this Pokemon into its Bond form.', go => ({
				onAfterUseItem(item, pokemon) { if (pokemon === this.effectState.target) go(this, pokemon); },
				onModifyMove(move, attacker) {
					if (move.id === 'gigatonhammer' && attacker.species.name === 'Tinkaton-Machina' && !attacker.transformed) {
						move.basePower = 140;
						if (move.flags && move.flags.cantusetwice) { move.flags = Object.assign({}, move.flags); delete move.flags.cantusetwice; }
					}
				},
				// the engine locks Gigaton Hammer after its use, just before this runs: the Bond form may use it in a row
				onTrapPokemon(pokemon) {
					if (pokemon.species.name !== 'Tinkaton-Machina' || pokemon.transformed) return;
					for (const slot of pokemon.moveSlots) {
						if (slot.id === 'gigatonhammer' && slot.disabled && slot.disabledSource === slot.move) { slot.disabled = false; slot.disabledSource = ''; }
					}
				},
			})),
			charmbond: bond('cinccino', 'Cinccino-Charm', 'Charm Bond', 'Landing five hits with a multi-hit move in one turn turns this Pokemon into its Bond form.', go => ({
				onAfterMoveSecondarySelf(source, target, move) { if (move.multihit && move.hit >= 5) go(this, source); },
			})),
		};
		return Object.assign(bonds, {
			draconic: pinch('Dragon'),
			flurry: pinch('Ice'),
			twinkle: pinch('Fairy'),
			surge: pinch('Electric'),
			malice: pinch('Dark'),
			fatalize: typeChange('Normal', 'Dark'),
			spoiledgoods: typeChange('Grass', 'Poison'),
			ampedvoice: {
				onModifyTypePriority: -1,
				onModifyType(move, pokemon) {
					if (move.flags.sound && !pokemon.volatiles['dynamax']) move.type = 'Electric';
				},
			},
			stoneheart: {
				onModifyAtkPriority: 5,
				onModifyAtk(atk, attacker, defender, move) { if (move.type === 'Rock') return this.chainModify(1.5); },
				onModifySpAPriority: 5,
				onModifySpA(spa, attacker, defender, move) { if (move.type === 'Rock') return this.chainModify(1.5); },
			},
			strongpsyche: {
				onModifySpAPriority: 5,
				onModifySpA(spa) { return this.chainModify(2); },
			},
			checkmate: perFaintedFoe,
			unrelentingstampede: perFaintedFoe,
			valorheart: {
				onAllyBasePowerPriority: 22,
				onAllyBasePower(basePower, attacker, defender, move) { return this.chainModify([4915, 4096]); },
			},
			precedence: {
				onBasePowerPriority: 21,
				onBasePower(basePower, attacker, defender, move) { if (move.priority > 0) return this.chainModify([5325, 4096]); },
			},
			pureguise: {
				onBasePowerPriority: 21,
				onBasePower(basePower, attacker) { if (attacker.hp === attacker.maxhp) return this.chainModify([5325, 4096]); },
			},
			direambush: {
				onBasePowerPriority: 21,
				onBasePower(basePower, attacker, defender) {
					if (defender && this.queue.willMove(defender)) return this.chainModify([5325, 4096]);
				},
			},
			intercept: {
				onBasePowerPriority: 21,
				onBasePower(basePower, attacker, defender) {
					if (defender && !defender.activeTurns) return this.chainModify([5325, 4096]);
				},
			},
			hadroncell: {
				onBasePowerPriority: 21,
				onBasePower(basePower, attacker) { if (this.field.isTerrain('electricterrain')) return this.chainModify([5325, 4096]); },
			},
			orichalcumscale: {
				onBasePowerPriority: 21,
				onBasePower(basePower, attacker) {
					if (['sunnyday', 'desolateland'].includes(attacker.effectiveWeather())) return this.chainModify([5325, 4096]);
				},
			},
			torquestep: {
				onBasePowerPriority: 23,
				onBasePower(basePower, attacker, defender, move) {
					if ((move.flags && move.flags.kick) || /kick/i.test(move.name)) return this.chainModify([5325, 4096]);
				},
			},
			conviction: {
				onModifyDamage(damage, source, target, move) {
					if (move && target.getMoveHitData(move).typeMod > 0) return this.chainModify([5120, 4096]);
				},
			},
			igneous: {
				onSourceModifyAtkPriority: 6,
				onSourceModifyAtk(atk, attacker, defender, move) { if (move.type === 'Fire' || move.type === 'Water') return this.chainModify(0.5); },
				onSourceModifySpAPriority: 5,
				onSourceModifySpA(atk, attacker, defender, move) { if (move.type === 'Fire' || move.type === 'Water') return this.chainModify(0.5); },
			},
			tempestveil: {
				onSourceModifyDamage(damage, source, target, move) {
					if (!this.checkMoveMakesContact(move, source, target)) return this.chainModify(0.5);
				},
			},
			accretionshell: {
				onSourceModifyDamage(damage, source, target, move) {
					if (move && source.hasType(move.type)) return this.chainModify([2731, 4096]);
				},
			},
			welkintorch: {
				onDamage(damage, target, source, effect) {
					if (effect.effectType !== 'Move') {
						if (effect.effectType === 'Ability') this.add('-activate', source, 'ability: ' + effect.name);
						return false;
					}
				},
			},
			steamforged: {
				onDamagePriority: 1,
				onDamage(damage, target, source, effect) { if (effect && effect.id === 'brn') return false; },
			},
			guardian: {
				onSetStatus(status, target, source, effect) {
					if (effect && effect.status) this.add('-immune', target, '[from] ability: Guardian');
					return false;
				},
				onTryAddVolatile(status, target) {
					if (status.id === 'flinch' || status.id === 'yawn') return null;
				},
			},
			resolute: {
				onTryAddVolatile(status, target) {
					if (status.id === 'flinch' || status.id === 'taunt') return null;
				},
			},
			evilsbane: immuneTo(function (move, source) { return move.type === 'Dark' || !!move.pranksterBoosted; }, "Evil's Bane"),
			photonomy: immuneTo(function (move) { return isBeam(move); }, 'Photonomy'),
			altruistic: {
				onTryHitPriority: 1,
				onTryHit(target, source, move) {
					if (target !== source && move.type === 'Fighting') {
						if (!this.heal(target.baseMaxhp / 4)) this.add('-immune', target, '[from] ability: Altruistic');
						return null;
					}
				},
			},
			geyser: {
				onTryHitPriority: 1,
				onTryHit(target, source, move) {
					if (target !== source && move.type === 'Water') {
						this.add('-immune', target, '[from] ability: Geyser');
						return null;
					}
				},
				onModifyMove(move) {
					if (!move.secondaries) return;
					for (const s of move.secondaries) if (s.status === 'brn' && s.chance) s.chance = Math.min(100, s.chance * 2);
				},
			},
			usurper: {
				onDamagingHit(damage, target, source, move) {
					if (this.checkMoveMakesContact(move, source, target)) source.addVolatile('confusion', target);
				},
			},
			wondermist: {
				onDamagingHit(damage, target, source, move) {
					if (this.checkMoveMakesContact(move, source, target) && !source.status) source.addVolatile('yawn', target);
				},
			},
			sleepsentinel: {
				onDamagingHitOrder: 1,
				onDamagingHit(damage, target, source, move) {
					if (target.status === 'slp' && this.checkMoveMakesContact(move, source, target, true)) this.damage(source.baseMaxhp / 8, source, target);
				},
			},
			fierytouch: {
				onSourceDamagingHit(damage, target, source, move) {
					if (target.hasAbility('shielddust') || target.hasItem('covertcloak')) return;
					if (this.checkMoveMakesContact(move, target, source) && this.randomChance(3, 10)) target.trySetStatus('brn', source);
				},
			},
			shadowpuppeteer: {
				onModifyMove(move) {
					if (move.type !== 'Ghost' || move.category === 'Status') return;
					move.secondaries = (move.secondaries || []).concat([{chance: 30, volatileStatus: 'confusion'}]);
				},
			},
			pyroclastic: {
				onBasePowerPriority: 23,
				onBasePower(basePower, attacker, defender, move) { if (move.type === 'Rock') return this.chainModify([5325, 4096]); },
				onModifyMove(move) {
					if (move.type !== 'Rock' || move.category === 'Status') return;
					move.secondaries = (move.secondaries || []).concat([{chance: 10, status: 'brn'}]);
				},
			},
			usurped: {
				onTryHitPriority: 1,
				onTryHit(target, source, move) {
					if (target !== source && move.type === 'Poison') { this.add('-immune', target, '[from] ability: Usurped'); return null; }
				},
				onStart(pokemon) {
					if (pokemon.hp !== pokemon.maxhp) return;
					for (const foe of pokemon.adjacentFoes()) foe.addVolatile('taunt', pokemon);
				},
			},
			brilliance: onEntryDrop('spa'),
			eerieoverture: onEntryDrop('spe'),
			exalt: {
				onStart(pokemon) {
					for (const foe of pokemon.adjacentFoes()) {
						if (!foe.hasType('Dragon') && foe.addType('Dragon')) this.add('-start', foe, 'typeadd', 'Dragon', '[from] ability: Exalt');
					}
				},
			},
			breach: {
				onStart(pokemon) {
					for (const h of ['spikes', 'toxicspikes', 'stealthrock', 'stickyweb', 'gmaxsteelsurge']) {
						if (pokemon.side.removeSideCondition(h)) this.add('-sideend', pokemon.side, this.dex.conditions.get(h).name, '[from] ability: Breach', '[of] ' + pokemon);
					}
				},
			},
			unchained: {
				onStart(pokemon) { if (!pokemon.item) this.boost({spe: 1}, pokemon); },
			},
			abyssalneigh: onKo({spd: 1}),
			asonelochtrier: onKo({spd: 1}),
			paragon: onKo({spa: 1}),
			fabled: onKo({atk: 1, def: 1, spa: 1, spd: 1, spe: 1}),
			// mid-season change 2026-12: its contact moves make contact again
			monarchspole: Object.assign(onKo({spe: 1}), {onModifyMove: undefined}),
			// mid-season changes 2026-12 to abilities the base game has too
			afterburner: {
				onBasePowerPriority: 21,
				onBasePower(basePower, source, target, move) {
					if (move.category !== 'Status' && !source.isGrounded() && target.isGrounded() &&
						(source.hasType(move.type) || move.id === 'technobeam')) return this.chainModify([5325, 4096]);
				},
			},
			flashfire: {
				onTryHit(target, source, move) {
					if (target !== source && move.type === 'Fire') {
						move.accuracy = true;
						if (!target.addVolatile('flashfire')) this.add('-immune', target, '[from] ability: Flash Fire');
						return null;
					}
				},
				// the boost stays when the ability goes (Mega Evolution); leaving the field still ends it
				onEnd(pokemon) {},
				condition: {
					noCopy: true,
					onStart(target) { this.add('-start', target, 'ability: Flash Fire'); },
					onModifyAtkPriority: 5,
					onModifyAtk(atk, attacker, defender, move) { if (move.type === 'Fire') return this.chainModify(1.5); },
					onModifySpAPriority: 5,
					onModifySpA(atk, attacker, defender, move) { if (move.type === 'Fire') return this.chainModify(1.5); },
					onEnd(target) { this.add('-end', target, 'ability: Flash Fire', '[silent]'); },
				},
			},
			stalwart: {
				onModifyMovePriority: 1,
				onModifyMove(move) {
					move.tracksTarget = move.target !== 'scripted';
					move.flags = Object.assign({}, move.flags, {bypasssub: 1});
				},
			},
			toxicboost: {
				onBasePowerPriority: 19,
				onBasePower(basePower, attacker, defender, move) {
					if ((attacker.status === 'psn' || attacker.status === 'tox') && move.category === 'Physical') return this.chainModify(2);
				},
			},
			healer: {
				onResidualOrder: 5,
				onResidualSubOrder: 3,
				onResidual(pokemon) {
					for (const ally of pokemon.adjacentAllies()) {
						if (ally.status && this.randomChance(1, 2)) {
							this.add('-activate', pokemon, 'ability: Healer');
							ally.cureStatus();
						}
					}
				},
			},
			prowler: {
				onSourceAfterFaint(length, target, source, effect) {
					if (effect && effect.effectType === 'Move') this.heal(source.baseMaxhp / 3, source);
				},
			},
			hollowheart: {
				onAnyFaintPriority: 1,
				onAnyFaint(target) { if (target !== this.effectState.target) this.boost({spa: 1}, this.effectState.target); },
			},
			quickwit: {
				onModifyPriority(priority, pokemon, target, move) {
					if (move && move.category !== 'Status' && move.basePower > 0 && move.basePower < 60) return priority + 1;
				},
			},
			ragnarok: {
				onModifyMove(move) {
					if (Array.isArray(move.multihit) && move.multihit.length) move.multihit = [Math.max(3, move.multihit[0]), Math.max(3, move.multihit[1])];
				},
			},
			marvel: {
				onModifyCritRatio(critRatio, source) { if (!source.activeTurns) return 5; },
			},
			reap: {
				onModifyMove(move) { if (move.flags && move.flags.slicing) move.willCrit = true; },
			},
			confusionconjurer: {
				onModifyCritRatio(critRatio, source, target) { if (target && target.volatiles['confusion']) return 5; },
			},
			necromancy: {
				onModifyMove(move) { if (move.category === 'Physical') move.overrideOffensiveStat = 'spa'; },
			},
			vorpal: {
				onModifySpe(spe, pokemon) { if (pokemon.status) return this.chainModify(1.5); },
			},
			fulltilt: choiceLocked('Spe'),
			eternalchime: choiceLocked('SpA'),
			covenant: {
				onModifyAtkPriority: 5,
				onModifyAtk(atk, pokemon) { return this.chainModify(pokemon.hp <= pokemon.maxhp / 2 ? 2 : 0.5); },
				onModifySpe(spe, pokemon) { if (pokemon.hp > pokemon.maxhp / 2) return this.chainModify(0.5); },
			},
			chronostasis: {
				onAnyModifySpe(spe, pokemon) {
					if (!pokemon.hasAbility('chronostasis')) return this.chainModify(0.75);
				},
			},
			winterarbiter: {
				onResidualOrder: 28,
				onResidual(pokemon) {
					if (['snow', 'hail'].includes(pokemon.effectiveWeather()) && !this.effectState.boosted) {
						this.effectState.boosted = true;
						this.boost({atk: 1}, pokemon);
					}
				},
			},
			emperorwake: {
				onResidualOrder: 28, onResidualSubOrder: 2,
				onResidual(pokemon) {
					if (['raindance', 'primordialsea'].includes(pokemon.effectiveWeather()) && pokemon.activeTurns) this.boost({atk: 1}, pokemon);
				},
			},
			sanddweller: {
				onWeather(target, source, effect) { if (effect.id === 'sandstorm') this.heal(target.baseMaxhp / 16); },
				onImmunity(type) { if (type === 'sandstorm') return false; },
			},
			taproot: {
				onResidualOrder: 5, onResidualSubOrder: 4,
				onResidual(pokemon) { if (!this.effectState.lost) this.heal(pokemon.baseMaxhp / 16); },
				onDamagingHit(damage, target, source, move) { if (target.getMoveHitData(move).typeMod > 0) this.effectState.lost = true; },
			},
			monarch: {
				onResidualOrder: 5, onResidualSubOrder: 3,
				onResidual(pokemon) {
					if (pokemon.hp === pokemon.maxhp && pokemon.status) { this.add('-activate', pokemon, 'ability: Monarch'); pokemon.cureStatus(); }
				},
			},
			effluence: {
				onSwitchOut(pokemon) { if (pokemon.status) pokemon.clearStatus(); },
			},
			wishreaper: {
				onSwitchOut(pokemon) {
					for (const foe of pokemon.side.foe.active) if (foe && !foe.fainted) this.boost({spa: -1}, foe, pokemon, null, true);
				},
			},
			transience: {
				onAfterMoveSecondarySelf(pokemon, target, move) {
					if (move.totalDamage && !pokemon.forceSwitchFlag) this.heal(move.totalDamage / 4, pokemon);
				},
			},
			skyward: {
				onModifyMove(move, pokemon) {
					if (pokemon.effectiveWeather() && move.accuracy !== true) move.accuracy = true;
				},
			},
			aromatic: {
				onAfterMoveSecondarySelf(pokemon, target, move) {
					if (move.type === 'Fairy' && move.category !== 'Status') this.field.setTerrain('mistyterrain');
				},
			},
			redress: {
				onDamagingHit(damage, target, source, move) { if (move.type === 'Dark') this.boost({spe: 1}, target); },
			},
			renegade: {
				onDamagingHit(damage, target, source, move) {
					if (move.type === 'Dark') this.effectState.hits = (this.effectState.hits || 0) + 1;
				},
				onBasePowerPriority: 21,
				onBasePower(basePower) {
					const n = this.effectState.hits || 0;
					if (n) return this.chainModify([4096 + 819 * n, 4096]);
				},
			},
			deathdefiance: {
				onDamagePriority: -30,
				onDamage(damage, target, source, effect) {
					if (this.effectState.used || !effect || effect.effectType !== 'Move' || damage < target.hp) return;
					if (target.getMoveHitData(effect).typeMod > 0) return;
					this.effectState.used = true;
					this.add('-ability', target, 'Death Defiance');
					return target.hp - 1;
				},
			},
			swordofcorruption: {
				onResidualOrder: 28,
				onResidual(pokemon) {
					for (const foe of pokemon.side.foe.active) if (foe && !foe.fainted && foe.status === 'par') this.boost({def: -1}, foe, pokemon);
				},
			},
			vesselofcorruption: {
				onResidualOrder: 28,
				onResidual(pokemon) {
					for (const foe of pokemon.side.foe.active) {
						if (foe && !foe.fainted && Object.values(foe.boosts).some(v => v)) { foe.clearBoosts(); this.add('-clearboost', foe, '[from] ability: Vessel of Corruption'); }
					}
				},
			},
			beadsofcorruption: {
				onResidualOrder: 28,
				onResidual(pokemon) {
					const last = pokemon.lastMove;
					if (last && last.type === 'Poison' && last.category !== 'Status' && pokemon.moveThisTurn) pokemon.side.foe.addSideCondition('toxicspikes');
				},
			},
		});
	})(),

	moves: {
		cogniblast: {
			basePowerCallback(pokemon) { return 70 + 15 * ((pokemon.m && pokemon.m.cogniblast) || 0); },
			onAfterMove(pokemon) { pokemon.m = pokemon.m || {}; pokemon.m.cogniblast = (pokemon.m.cogniblast || 0) + 1; },
			condition: undefined,
		},
		wretchedstab: {
			basePowerCallback(pokemon) { return 20 + 5 * pokemon.side.pokemon.filter(p => p.fainted).length; },
		},
		searingclaws: {
			basePowerCallback(pokemon, target, move) { return target.status === 'brn' ? move.basePower * 2 : move.basePower; },
		},
		teslablitz: {
			basePowerCallback(pokemon, target, move) { return pokemon.item ? move.basePower : move.basePower * 2; },
		},
		flareup: {
			basePowerCallback(pokemon) { return 70 + 35 * Math.min(4, pokemon.timesAttacked || 0); },
		},
		fissionblast: {
			basePowerCallback(pokemon, target, move) { return pokemon.hp * 2 < pokemon.maxhp ? move.basePower / 2 : move.basePower; },
		},
		reckoning: {
			basePowerCallback(pokemon, target, move) {
				const hit = pokemon.attackedBy.some(a => this.dex.moves.get(a.move).type === 'Dark');
				return hit ? move.basePower * 2 : move.basePower;
			},
		},
		quillstorm: {
			basePowerCallback(pokemon, target, move) { return 10 * move.hit; },
		},
		// mid-season change 2026-12: always 100 power, only the type depends on the Stinger
		titanbuster: {
			basePower: 100,
			basePowerCallback: undefined,
			onModifyType(move, pokemon) {
				const map = {metalstinger: 'Steel', rockystinger: 'Rock', venomousstinger: 'Poison', grassystinger: 'Grass'};
				if (map[pokemon.item]) move.type = map[pokemon.item];
			},
		},
		iaislash: {
			onTry(source, target) {
				const action = this.queue.willMove(target);
				const move = action && action.choice === 'move' ? action.move : null;
				if (!move || move.category === 'Status' && move.id !== 'mefirst' || target.volatiles['mustrecharge']) {
					this.add('-fail', source);
					this.attrLastMove('[still]');
					return null;
				}
			},
			condition: undefined,
		},
		pressurize: {
			onHit(pokemon) {
				if (pokemon.status !== 'brn') return false;
				return !!this.heal(pokemon.baseMaxhp / 2, pokemon);
			},
		},
		solardance: {
			onHit(target) {
				if (target.hp <= target.maxhp / 2 || target.boosts.spa >= 6 || target.maxhp === 1) return false;
				this.directDamage(target.maxhp / 2);
				this.boost({spa: 12}, target);
			},
		},
		heatsiphon: {
			onHit(target, source) {
				if (target.status !== 'brn') return false;
				target.cureStatus();
				target.clearBoosts();
				this.add('-clearboost', target);
				this.heal(source.baseMaxhp / 2, source);
			},
		},
		piezoshift: {
			onHit(pokemon) {
				const spa = pokemon.boosts.spa;
				pokemon.boosts.spa = pokemon.boosts.spe;
				pokemon.boosts.spe = spa;
				this.add('-swapboost', pokemon, pokemon, 'spa, spe', '[from] move: Piezo Shift');
			},
		},
		bizarreelixir: {
			onHit(pokemon) {
				this.boost({spa: 1, spe: 1}, pokemon);
				if (pokemon.item) pokemon.useItem();
			},
		},
		biteofwinter: {
			onHit(pokemon) {
				const w = pokemon.effectiveWeather();
				const f = ['snow', 'hail'].includes(w) ? 2 / 3 : w ? 1 / 4 : 1 / 2;
				return !!this.heal(this.modify(pokemon.maxhp, f));
			},
		},
		scarletdance: {
			onHit(target, source) {
				for (const ally of source.side.pokemon) {
					if (ally === source || ally.fainted || ally.hp >= ally.maxhp) continue;
					ally.hp = Math.min(ally.maxhp, ally.hp + Math.floor(ally.maxhp / 3));
					if (ally.isActive) this.add('-heal', ally, ally.getHealth);
				}
			},
		},
	},

	items: {
		// the stingers only change the type of Titan Buster (done in that move)
		metalstinger: {}, rockystinger: {}, venomousstinger: {}, grassystinger: {},
		stormpeakmask: {
			onBasePowerPriority: 15,
			onBasePower(basePower, user) { if (user.baseSpecies.name.startsWith('Ogerpon')) return this.chainModify([4915, 4096]); },
		},
		vilevial: {
			onBasePowerPriority: 15,
			onBasePower(basePower, user, target, move) {
				if (user.baseSpecies.name.startsWith('Venomicon') && (move.type === 'Poison' || move.type === 'Flying')) return this.chainModify([4915, 4096]);
			},
		},
	},
})
