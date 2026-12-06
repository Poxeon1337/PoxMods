// Built from Delta Showdown (github.com/deadslayer9000/pokemon-showdown, MIT licence, see LICENSE-delta-showdown) at 2026-12-06
exports.BattleAbilities = {noability:{isNonstandard:"Past",flags:{},name:"No Ability",rating:0.1,num:0,shortDesc:"Does nothing.",desc:"Does nothing."},
abyssalneigh:{onSourceAfterFaint(length, target, source, effect) {
            if (effect && effect.effectType === "Move") {
                this.boost({ spd: length }, source);
            }
        },flags:{},name:"Abyssal Neigh",rating:3,num:-42,shortDesc:"This Pokemon's Sp. Def is raised by 1 stage if it attacks and KOes another Pokemon.",desc:"This Pokemon's Sp. Def is raised by 1 stage if it attacks and KOes another Pokemon."},
adaptability:{flags:{},name:"Adaptability",rating:4,num:91,desc:"This Pokemon's moves that match one of its types have a same-type attack bonus (STAB) of 2 instead of 1.5.",shortDesc:"This Pokemon's same-type attack bonus (STAB) is 2 instead of 1.5."},
aerilate:{onModifyTypePriority:-1,onBasePowerPriority:23,flags:{},name:"Aerilate",rating:4,num:184,desc:"This Pokemon's Normal-type moves become Flying-type moves and have their power multiplied by 1.2. This effect comes after other effects that change a move's type, but before Ion Deluge and Electrify's effects.",shortDesc:"This Pokemon's Normal-type moves become Flying type and have 1.2x power."},
aftermath:{onDamagingHitOrder:1,flags:{},name:"Aftermath",rating:2,num:106,desc:"If this Pokemon is knocked out with a contact move, that move's user loses 1/4 of its maximum HP, rounded down. This effect is prevented if the move's user has the Magic Guard Ability or if any active Pokemon has the Damp Ability.",shortDesc:"If this Pokemon is KOed with a contact move, that move's user loses 1/4 its max HP."},
airlock:{suppressWeather:true,flags:{},name:"Air Lock",rating:1.5,num:76,shortDesc:"While this Pokemon is active, the effects of weather conditions are disabled.",desc:"While this Pokemon is active, the effects of weather conditions are disabled."},
altruistic:{onTryHit(target, source, move) {
            if (target !== source && move.type === "Fighting") {
                if (!this.heal(target.baseMaxhp / 4)) {
                    this.add("-immune", target, "[from] ability: Altruistic");
                }
                return null;
            }
        },onResidual(target, source, effect) {
            for (const ally of target.adjacentAllies()) {
                const myItem = target.takeItem();
                if (!myItem)
                    return;
                if (!this.singleEvent("TakeItem", myItem, target.itemState, target, ally, this.effect, myItem) ||
                    !ally.setItem(myItem)) {
                    ally.item = myItem.id;
                    return;
                }
                this.add("-activate", target, "ability: Altruistic", myItem, `[of] ${target}`);
                this.hint(`${target.name} gave its ${myItem.name} to ${ally.name}`);
                break;
            }
        },flags:{breakable:1},name:"Altruistic",rating:3,num:-70,desc:"This Pokemon is immune to Fighting-type attacks, and additionally heals 25% HP when hit by one. If the user's ally has no item, the user gives its item to its ally.",shortDesc:"Heals 25% HP from Fighting moves; Fighting immmunity. Gives its item to itemless ally."},
analytic:{onBasePowerPriority:21,flags:{},name:"Analytic",rating:2.5,num:148,desc:"The power of this Pokemon's move is multiplied by 1.3 if it is the last to move in a turn. Does not affect Doom Desire and Future Sight.",shortDesc:"This Pokemon's attacks have 1.3x power if it is the last to move in a turn."},
angerpoint:{flags:{},name:"Anger Point",rating:1,num:83,desc:"If this Pokemon, but not its substitute, is struck by a critical hit, its Attack is raised by 12 stages.",shortDesc:"If this Pokemon (not its substitute) takes a critical hit, its Attack is raised 12 stages."},
angershell:{flags:{},name:"Anger Shell",rating:3,num:271,desc:"When this Pokemon has more than 1/2 its maximum HP and takes damage from an attack bringing it to 1/2 or less of its maximum HP, its Attack, Special Attack, and Speed are raised by 1 stage, and its Defense and Special Defense are lowered by 1 stage. This effect applies after all hits from a multi-hit move. This effect is prevented if the move had a secondary effect removed by the Sheer Force Ability.",shortDesc:"At 1/2 or less of this Pokemon's max HP: +1 Atk, Sp. Atk, Spe, and -1 Def, Sp. Def."},
anticipation:{flags:{},name:"Anticipation",rating:0.5,num:107,desc:"On switch-in, this Pokemon is alerted if any opposing Pokemon has an attacking move with a type that is super effective against this Pokemon, or any OHKO move. This effect considers Hidden Power to be its determined type, and every other move to be its original type.",shortDesc:"On switch-in, this Pokemon shudders if any foe has a supereffective or OHKO move."},
arenatrap:{flags:{},name:"Arena Trap",rating:5,num:71,desc:"Prevents opposing Pokemon from choosing to switch out unless they are airborne, are holding a Shed Shell, or are a Ghost type.",shortDesc:"Prevents opposing Pokemon from choosing to switch out unless they are airborne."},
armortail:{flags:{breakable:1},name:"Armor Tail",rating:2.5,num:296,desc:"Priority moves used by opposing Pokemon targeting this Pokemon or its allies are prevented from having an effect.",shortDesc:"This Pokemon and its allies are protected from opposing priority moves."},
aromaveil:{flags:{breakable:1},name:"Aroma Veil",rating:2,num:165,desc:"This Pokemon and its allies cannot become affected by Attract, Disable, Encore, Heal Block, Taunt, or Torment.",shortDesc:"Protects user/allies from Attract, Disable, Encore, Heal Block, Taunt, and Torment."},
asoneglastrier:{onSwitchInPriority:1,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"As One (Glastrier)",rating:3.5,num:266,shortDesc:"Combination of the Unnerve and Chilling Neigh Abilities.",desc:"Combination of the Unnerve and Chilling Neigh Abilities."},
asonespectrier:{onSwitchInPriority:1,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"As One (Spectrier)",rating:3.5,num:267,shortDesc:"Combination of the Unnerve and Grim Neigh Abilities.",desc:"Combination of the Unnerve and Grim Neigh Abilities."},
aurabreak:{flags:{breakable:1},name:"Aura Break",rating:1,num:188,desc:"While this Pokemon is active, the effects of the Dark Aura and Fairy Aura Abilities are reversed, multiplying the power of Dark- and Fairy-type moves, respectively, by 3/4 instead of 1.33.",shortDesc:"While this Pokemon is active, the Dark Aura and Fairy Aura power modifier is 0.75x."},
auraguard:{onSourceModifyDamage(damage, source, target, move) {
            if (move.flags['contact'])
                return this.chainModify(0.5);
        },flags:{breakable:1},name:"Aura Guard",rating:3.5,num:319,shortDesc:"This Pokemon receives 1/2 damage from contact moves.",desc:"This Pokemon receives 1/2 damage from contact moves."},
baddreams:{onResidualOrder:28,onResidualSubOrder:2,flags:{},name:"Bad Dreams",rating:1.5,num:123,desc:"Causes opposing Pokemon to lose 1/8 of their maximum HP, rounded down, at the end of each turn if they are asleep.",shortDesc:"Causes sleeping foes to lose 1/8 of their max HP at the end of each turn."},
ballfetch:{flags:{},name:"Ball Fetch",rating:0,num:237,shortDesc:"No competitive use.",desc:"No competitive use."},
battery:{onAllyBasePowerPriority:22,flags:{},name:"Battery",rating:0,num:217,shortDesc:"This Pokemon's allies have the power of their special attacks multiplied by 1.3.",desc:"This Pokemon's allies have the power of their special attacks multiplied by 1.3."},
battlearmor:{onCriticalHit:false,flags:{breakable:1},name:"Battle Armor",rating:1,num:4,shortDesc:"This Pokemon cannot be struck by a critical hit.",desc:"This Pokemon cannot be struck by a critical hit."},
battlebond:{onModifyMovePriority:-1,flags:{},name:"Battle Bond",rating:4,num:210,desc:"If this Pokemon is a Greninja, it transforms into Ash-Greninja if it attacks and knocks out another Pokemon. If this Pokemon is an Ash-Greninja, its Water Shuriken has 20 power and always hits three times.",shortDesc:"After KOing a Pokemon: becomes Ash-Greninja, Water Shuriken: 20 power, hits 3x."},
beadsofruin:{flags:{},name:"Beads of Ruin",rating:4.5,num:284,shortDesc:"Active Pokemon without this Ability have their Special Defense multiplied by 0.75.",desc:"Active Pokemon without this Ability have their Special Defense multiplied by 0.75."},
beastboost:{flags:{},name:"Beast Boost",rating:3.5,num:224,desc:"This Pokemon's highest stat is raised by 1 stage if it attacks and knocks out another Pokemon. Stat stage changes are not considered. If multiple stats are tied, Attack, Defense, Special Attack, Special Defense, and Speed are prioritized in that order.",shortDesc:"This Pokemon's highest stat is raised by 1 if it attacks and KOes another Pokemon."},
berserk:{flags:{},name:"Berserk",rating:2,num:201,desc:"When this Pokemon has more than 1/2 its maximum HP and takes damage from an attack bringing it to 1/2 or less of its maximum HP, its Special Attack is raised by 1 stage. This effect applies after all hits from a multi-hit move. This effect is prevented if the move had a secondary effect removed by the Sheer Force Ability.",shortDesc:"This Pokemon's Sp. Atk is raised by 1 when it reaches 1/2 or less of its max HP."},
bigpecks:{flags:{breakable:1},name:"Big Pecks",rating:0.5,num:145,shortDesc:"Prevents other Pokemon from lowering this Pokemon's Defense stat stage.",desc:"Prevents other Pokemon from lowering this Pokemon's Defense stat stage."},
blaze:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Blaze",rating:2,num:66,desc:"When this Pokemon has 1/3 or less of its maximum HP, rounded down, its offensive stat is multiplied by 1.5 while using a Fire-type attack.",shortDesc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Fire attacks."},
blazingswap:{onTryHit(target, source, move) {
            if (target !== source && move.type === "Fire") {
                this.add("-immune", target, "[from] ability: Blazing Swap");
                return null;
            }
        },onModifyMovePriority:1,onModifyMove(move, pokemon, defender) {
            if (pokemon.species.baseSpecies !== "Aegislash-Delta" ||
                pokemon.transformed ||
                move.name === "Enflame")
                return;
            if (move.category === "Status" && move.id !== "infernalshield")
                return;
            const targetForme = move.id === "infernalshield" ? "Aegislash-Delta" : "Aegislash-Delta-Blade";
            if (pokemon.species.name !== targetForme)
                pokemon.formeChange(targetForme);
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Blazing Swap",rating:4,num:-63,shortDesc:"Swaps to Blade before attacks and Shield before Infernal Shield; Immune to Fire.",desc:"Swaps to Blade before attacks and Shield before Infernal Shield; Immune to Fire."},
boundless:{onStart(pokemon) {
            this.add("-ability", pokemon, "Boundless");
        },onModifyMove(move) {
            move.ignoreAbility = true;
        },onPrepareHit(source, target, move) {
            if (move.hasBounced ||
                move.flags["futuremove"] ||
                move.sourceEffect === "snatch" ||
                move.callsMove)
                return;
            if (move.type === "Ice" ||
                move.type === "Dragon" ||
                move.type === "Fire" ||
                move.type === "Electric") {
                const type = move.type;
                if (type && !source.hasType(type)) {
                    if (!source.addType(type))
                        return;
                    this.add("-start", source, "typechange", source.getTypes().join("/"), "[from] ability: Boundless");
                }
            }
        },flags:{},name:"Boundless",rating:3,num:-69,desc:"When using a Fire/Ice/Electric-type move, this pokemon becomes Dragon/Fire, Dragon/Ice, or Dragon/Electric respectively.",shortDesc:"Secondary type changes when using a Fire/Ice/Electric-type move + Mold Breaker."},
bulletproof:{flags:{breakable:1},name:"Bulletproof",rating:3,num:171,shortDesc:"This Pokemon is immune to bullet moves.",desc:"This Pokemon is immune to bullet moves."},
breach:{onSwitchIn(pokemon) {
            const sideConditions = [
                "spikes",
                "toxicspikes",
                "stealthrock",
                "stickyweb",
                "gmaxsteelsurge",
            ];
            for (const condition of sideConditions) {
                if (pokemon.side.removeSideCondition(condition)) {
                    this.add("-sideend", pokemon.side, this.dex.conditions.get(condition).name, "[from] ability: Breach", `[of] ${pokemon}`);
                    this.hint(`${pokemon.name}'s Breach removed ${this.dex.conditions.get(condition).name} from the battlefield.`);
                }
            }
        },flags:{},name:"Breach",rating:4,num:-36,shortDesc:"On switch in, this pokemon clears hazards.",desc:"On switch in, this pokemon clears hazards."},
brilliance:{onStart(pokemon) {
            let activated = false;
            for (const target of pokemon.adjacentFoes()) {
                if (!activated) {
                    this.add("-activate", pokemon, "ability: Brilliance");
                    activated = true;
                }
                if (target.volatiles["substitute"]) {
                    this.add("-immune", target);
                }
                else {
                    this.boost({ spa: -1 }, target, pokemon, null, true);
                }
            }
        },flags:{},name:"Brilliance",rating:3,num:-9,shortDesc:"On switch-in, this pokemon lowers the Special Attack of opponents by 1.",desc:"On switch-in, this pokemon lowers the Special Attack of opponents by 1."},
cheekpouch:{flags:{},name:"Cheek Pouch",rating:2,num:167,desc:"If this Pokemon eats a held Berry, it restores 1/3 of its maximum HP, rounded down, in addition to the Berry's effect. This effect can also activate after the effects of Bug Bite, Fling, Pluck, Stuff Cheeks, and Teatime if the eaten Berry had an effect on this Pokemon.",shortDesc:"If this Pokemon eats a Berry, it restores 1/3 of its max HP after the Berry's effect."},
chillingneigh:{flags:{},name:"Chilling Neigh",rating:3,num:264,desc:"This Pokemon's Attack is raised by 1 stage if it attacks and knocks out another Pokemon.",shortDesc:"This Pokemon's Attack is raised by 1 stage if it attacks and KOes another Pokemon."},
chlorophyll:{flags:{},name:"Chlorophyll",rating:3,num:34,desc:"If Sunny Day is active, this Pokemon's Speed is doubled. This effect is prevented if this Pokemon is holding a Utility Umbrella.",shortDesc:"If Sunny Day is active, this Pokemon's Speed is doubled."},
chromaticscales:{onSwitchInPriority:32,onStart(pokemon) {
            if (pokemon.hp >= pokemon.maxhp / 2) {
                const move1name = pokemon.moves[0];
                const move1type = this.dex.moves.get(move1name).type;
                const move2name = pokemon.moves[1];
                const move2type = this.dex.moves.get(move2name).type;
                this.debug(move1type);
                this.debug(move2type);
                const newtype = [move1type, move2type];
                if (pokemon.setType(newtype) && !pokemon.abilityState.chromaon) {
                    pokemon.abilityState.chromaon = true;
                    this.add("-start", pokemon, "typechange", newtype.join("/"), "[from] ability: Chromatic Scales");
                    this.add("-message", `${pokemon.name}'s type changed to ${newtype.join("/")} due to its Chromatic Scales!`);
                }
            }
        },onDamagingHit(damage, pokemon) {
            if (pokemon.hp < pokemon.maxhp / 2) {
                const regulartype = pokemon.baseTypes;
                ;
                if (pokemon.setType(regulartype) &&
                    pokemon.abilityState.chromaon != false) {
                    pokemon.abilityState.chromaon = false;
                    this.add("-start", pokemon, "typechange", regulartype.join("/"), "[from] ability: Chromatic Scales");
                    this.add("-message", `${pokemon.name}'s Chromatic Scales fell and changed its type back to ${regulartype.join("/")}`);
                }
            }
        },onAfterMove(pokemon) {
            if (pokemon.hp >= pokemon.maxhp / 2) {
                const move1name = pokemon.moves[0];
                const move1type = this.dex.moves.get(move1name).type;
                const move2name = pokemon.moves[1];
                const move2type = this.dex.moves.get(move2name).type;
                this.debug(move1type);
                this.debug(move2type);
                const newtype = [move1type, move2type];
                if (pokemon.setType(newtype) && !pokemon.abilityState.chromaon) {
                    pokemon.abilityState.chromaon = true;
                    this.add("-start", pokemon, "typechange", newtype.join("/"), "[from] ability: Chromatic Scales");
                    this.add("-message", `${pokemon.name}'s type changed to ${newtype.join("/")} due to its Chromatic Scales!`);
                }
            }
            else if (pokemon.hp < pokemon.maxhp / 2) {
                const regulartype = pokemon.baseTypes;
                if (pokemon.setType(regulartype) &&
                    pokemon.abilityState.chromaon != false) {
                    pokemon.abilityState.chromaon = false;
                    this.add("-start", pokemon, "typechange", regulartype.join("/"), "[from] ability: Chromatic Scales");
                    this.add("-message", `${pokemon.name}'s Chromatic Scales fell and changed its type back to ${regulartype.join("/")}`);
                }
            }
        },onResidualOrder:30,onResidual(pokemon) {
            if (pokemon.hp >= pokemon.maxhp / 2) {
                const move1name = pokemon.moves[0];
                const move1type = this.dex.moves.get(move1name).type;
                const move2name = pokemon.moves[1];
                const move2type = this.dex.moves.get(move2name).type;
                this.debug(move1type);
                this.debug(move2type);
                const newtype = [move1type, move2type];
                if (pokemon.setType(newtype) && !pokemon.abilityState.chromaon) {
                    pokemon.abilityState.chromaon = true;
                    this.add("-start", pokemon, "typechange", newtype.join("/"), "[from] ability: Chromatic Scales");
                    this.add("-message", `${pokemon.name}'s type changed to ${newtype.join("/")} due to its Chromatic Scales!`);
                }
            }
            else if (pokemon.hp < pokemon.maxhp / 2) {
                const regulartype = pokemon.baseTypes;
                if (pokemon.setType(regulartype) &&
                    pokemon.abilityState.chromaon != false) {
                    pokemon.abilityState.chromaon = false;
                    this.add("-start", pokemon, "typechange", regulartype.join("/"), "[from] ability: Chromatic Scales");
                    this.add("-message", `${pokemon.name}'s Chromatic Scales fell and changed its type back to ${regulartype.join("/")}`);
                }
            }
        },onSwitchOut(pokemon) {
            pokemon.abilityState.chromaon = false;
        },flags:{},name:"Chromatic Scales",rating:4,num:-49,shortDesc:"This Pokemon copies the types of its first two moveslots. Disabled below 50% HP.",desc:"This Pokemon copies the types of its first two moveslots. Disabled below 50% HP."},
chronocatalyst:{onSwitchInPriority:-2,onStart(pokemon) {
            this.singleEvent("WeatherChange", this.effect, this.effectState, pokemon);
            this.singleEvent("TerrainChange", this.effect, this.effectState, pokemon);
        },onWeatherChange(pokemon) {
            if (this.field.isWeather("sunnyday") ||
                this.field.isTerrain("electricterrain")) {
                pokemon.addVolatile("chronocatalyst");
            }
            else if (!pokemon.volatiles["chronocatalyst"]?.fromBooster &&
                !this.field.isWeather("sunnyday") &&
                !this.field.isTerrain("electricterrain")) {
                pokemon.removeVolatile("chronocatalyst");
            }
        },onTerrainChange(pokemon) {
            if (this.field.isWeather("sunnyday") ||
                this.field.isTerrain("electricterrain")) {
                pokemon.addVolatile("chronocatalyst");
            }
            else if (!pokemon.volatiles["chronocatalyst"]?.fromBooster &&
                !this.field.isWeather("sunnyday") &&
                !this.field.isTerrain("electricterrain")) {
                pokemon.removeVolatile("chronocatalyst");
            }
        },onEnd(pokemon) {
            delete pokemon.volatiles["chronocatalyst"];
            this.add("-end", pokemon, "Chrono Catalyst");
        },condition:{noCopy:true,onStart(pokemon, source, effect) {
                if (effect?.name === "Booster Energy") {
                    this.effectState.fromBooster = true;
                    this.add("-activate", pokemon, "ability: Chrono Catalyst", "[fromitem]");
                }
                else {
                    this.add("-activate", pokemon, "ability: Chrono Catalyst");
                }
                this.effectState.bestStat = pokemon.getBestStat(false, true);
                this.add("-start", pokemon, "chronocatalyst" + this.effectState.bestStat);
            },onModifyAtkPriority:5,onModifyAtk(atk, pokemon) {
                if (this.effectState.bestStat !== "atk" ||
                    pokemon.ignoringAbility())
                    return;
                this.debug("Chrono Catalyst atk boost");
                return this.chainModify([5325, 4096]);
            },onModifyDefPriority:6,onModifyDef(def, pokemon) {
                if (this.effectState.bestStat !== "def" ||
                    pokemon.ignoringAbility())
                    return;
                this.debug("Chrono Catalyst def boost");
                return this.chainModify([5325, 4096]);
            },onModifySpAPriority:5,onModifySpA(spa, pokemon) {
                if (this.effectState.bestStat !== "spa" ||
                    pokemon.ignoringAbility())
                    return;
                this.debug("Chrono Catalyst spa boost");
                return this.chainModify([5325, 4096]);
            },onModifySpDPriority:6,onModifySpD(spd, pokemon) {
                if (this.effectState.bestStat !== "spd" ||
                    pokemon.ignoringAbility())
                    return;
                this.debug("Chrono Catalyst spd boost");
                return this.chainModify([5325, 4096]);
            },onModifySpe(spe, pokemon) {
                if (this.effectState.bestStat !== "spe" ||
                    pokemon.ignoringAbility())
                    return;
                this.debug("Chrono Catalyst spe boost");
                return this.chainModify(1.5);
            },onEnd(pokemon) {
                this.add("-end", pokemon, "Chrono Catalyst");
            }},flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Chrono Catalyst",rating:4,num:-25,shortDesc:"If Sunny Day, E. Terrain, or Booster Energy active: highest stat 1.3x, 1.5x if Speed.",desc:"If Sunny Day, E. Terrain, or Booster Energy active: highest stat 1.3x, 1.5x if Speed."},
chronostasis:{onStart(pokemon) {
            if (this.suppressingAbility(pokemon))
                return;
            this.add("-ability", pokemon, "Chronostasis");
        },onAnyModifySpe(spe, pokemon) {
            const abilityHolder = this.effectState.target;
            if (pokemon.hasAbility("Chronostasis"))
                return;
            this.debug("Chronostasis Spe drop");
            return this.chainModify(0.75);
        },flags:{},name:"Chronostasis",rating:4,num:-50,shortDesc:"Active Pokemon without this Ability have their Speed multiplied by 0.75.",desc:"Active Pokemon without this Ability have their Speed multiplied by 0.75."},
clearbody:{flags:{breakable:1},name:"Clear Body",rating:2,num:29,shortDesc:"Prevents other Pokemon from lowering this Pokemon's stat stages.",desc:"Prevents other Pokemon from lowering this Pokemon's stat stages."},
cloudnine:{suppressWeather:true,flags:{},name:"Cloud Nine",rating:1.5,num:13,shortDesc:"While this Pokemon is active, the effects of weather conditions are disabled.",desc:"While this Pokemon is active, the effects of weather conditions are disabled."},
colorchange:{flags:{},name:"Color Change",rating:0,num:16,desc:"This Pokemon's type changes to match the type of the last move that hit it, unless that type is already one of its types. This effect applies after all hits from a multi-hit move. This effect is prevented if the move had a secondary effect removed by the Sheer Force Ability.",shortDesc:"This Pokemon's type changes to the type of a move it's hit by, unless it has the type."},
comatose:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Comatose",rating:4,num:213,desc:"This Pokemon is considered to be asleep and cannot become affected by a non-volatile status condition or Yawn.",shortDesc:"This Pokemon cannot be statused, and is considered to be asleep."},
commander:{onAnySwitchInPriority:-2,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Commander",rating:0,num:279,desc:"If this Pokemon is a Tatsugiri and a Dondozo is an active ally, this Pokemon goes into the Dondozo's mouth. The Dondozo has its Attack, Special Attack, Speed, Defense, and Special Defense raised by 2 stages. During the effect, the Dondozo cannot be switched out, this Pokemon cannot select an action, and attacks targeted at this Pokemon will be avoided but it will still take indirect damage. If this Pokemon faints during the effect, a Pokemon can be switched in as a replacement but the Dondozo remains unable to be switched out. If the Dondozo faints during the effect, this Pokemon regains the ability to select an action.",shortDesc:"If ally is Dondozo: this Pokemon cannot act or be hit, +2 to all Dondozo's stats."},
competitive:{flags:{},name:"Competitive",rating:2.5,num:172,desc:"This Pokemon's Special Attack is raised by 2 stages for each of its stat stages that is lowered by an opposing Pokemon.",shortDesc:"This Pokemon's Sp. Atk is raised by 2 for each of its stats that is lowered by a foe."},
compoundeyes:{onSourceModifyAccuracyPriority:-1,flags:{},name:"Compound Eyes",rating:3,num:14,shortDesc:"This Pokemon's moves have their accuracy multiplied by 1.3.",desc:"This Pokemon's moves have their accuracy multiplied by 1.3."},
conductor:{onModifyPriority(priority, pokemon, target, move) {
            if (move.id === "instruct" ||
                move.id === "encore" ||
                move.id === "tailwind") {
                return priority + 1;
            }
        },onTryHit(target, source, move) {
            if (target !== source && move.flags["sound"]) {
                this.add("-immune", target, "[from] ability: Conductor");
                return null;
            }
        },onAllyTryHitSide(target, source, move) {
            if (move.flags["sound"]) {
                this.add("-immune", this.effectState.target, "[from] ability: Conductor");
            }
        },flags:{},name:"Conductor",rating:3.5,num:-61,shortDesc:"Sound Immunity. Encore, Instruct, and Tailwind gain +1 priority.",desc:"Sound Immunity. Encore, Instruct, and Tailwind gain +1 priority."},
contrary:{flags:{breakable:1},name:"Contrary",rating:4.5,num:126,shortDesc:"If this Pokemon has a stat stage raised it is lowered instead, and vice versa.",desc:"If this Pokemon has a stat stage raised it is lowered instead, and vice versa."},
corrosion:{flags:{},name:"Corrosion",rating:2.5,num:212,shortDesc:"This Pokemon can poison or badly poison a Pokemon regardless of its typing.",desc:"This Pokemon can poison or badly poison a Pokemon regardless of its typing."},
corrosivesurge:{onStart(source) {
            this.field.setTerrain("corrosiveterrain");
        },flags:{},name:"Corrosive Surge",rating:3,num:-22,shortDesc:"On switch-in, this Pokemon summons Corrosive Terrain.",desc:"On switch-in, this Pokemon summons Corrosive Terrain."},
costar:{onSwitchInPriority:-2,flags:{},name:"Costar",rating:0,num:294,shortDesc:"On switch-in, this Pokemon copies all of its ally's stat stage changes.",desc:"On switch-in, this Pokemon copies all of its ally's stat stage changes."},
cottondown:{flags:{},name:"Cotton Down",rating:2,num:238,desc:"When this Pokemon is hit by an attack, the Speed of all other Pokemon on the field is lowered by 1 stage.",shortDesc:"If this Pokemon is hit, it lowers the Speed of all other Pokemon on the field 1 stage."},
covenant:{onStart(pokemon) {
            if (pokemon.hp > pokemon.maxhp / 2) {
                this.add("-ability", pokemon, "Covenant");
            }
        },onModifyAtk(atk, pokemon) {
            if (pokemon.hp > pokemon.maxhp / 2) {
                return this.chainModify(0.5);
            }
        },onModifySpe(spe, pokemon) {
            if (pokemon.hp > pokemon.maxhp / 2) {
                return this.chainModify(0.5);
            }
        },onResidual(pokemon) {
            if (pokemon.hp <= pokemon.maxhp / 2 &&
                pokemon.getAbility().id === "covenant") {
                this.add("-ability", pokemon, "Huge Power");
                pokemon.setAbility("hugepower");
            }
        },flags:{},name:"Covenant",rating:0,num:-41,shortDesc:"Atk and Spe are halved. This ability becomes Huge Power when under 50% HP.",desc:"Atk and Spe are halved. This ability becomes Huge Power when under 50% HP."},
crescendoswitch:{onStart(pokemon) {
            if (this.field.isTerrain("electricterrain")) {
                pokemon.formeChange("Meloetta-Omega-Amped");
            }
            else {
                if (pokemon.species.name === "Meloetta-Omega-Amped") {
                    this.add("-activate", pokemon, "ability: Crescendo Switch");
                    pokemon.formeChange("Meloetta-Omega");
                }
            }
        },onTerrainChange(target, source, sourceEffect) {
            if (this.field.isTerrain("electricterrain")) {
                if (target.species.name === "Meloetta-Omega") {
                    this.add("-activate", target, "ability: Crescendo Switch");
                    target.formeChange("Meloetta-Omega-Amped");
                }
            }
            else {
                if (target.species.name === "Meloetta-Omega-Amped") {
                    target.formeChange("Meloetta-Omega");
                }
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Crescendo Switch",rating:4,num:-74,shortDesc:"If Meloetta-Omega, changes forme to Amped if Electric Terrain is active.",desc:"If Meloetta-Omega, changes forme to Amped if Electric Terrain is active."},
crescentform:{onBasePowerPriority:7,onBasePower(basePower, source, target, move) {
            if (move.flags["beam"] || move.flags["pulse"]) {
                this.hint(`${source.name}'s Crescent form increased ${move.name}'s power!`);
                return this.chainModify([5325, 4096]);
            }
        },onSourceModifyDamage(damage, source, target, move) {
            if (move.flags["beam"] || move.flags["pulse"]) {
                this.hint(`${target.name}'s Crescent form decreased ${move.name}'s power!`);
                return this.chainModify(0.5);
            }
        },flags:{breakable:1},name:"Crescent Form",rating:3,num:-57,shortDesc:"Takes 50% less from, and deals 30% more damage with Beam, Pulse, and Light moves.",desc:"Takes 50% less from, and deals 30% more damage with Beam, Pulse, and Light moves."},
cudchew:{onResidualOrder:28,onResidualSubOrder:2,flags:{},name:"Cud Chew",rating:2,num:291,shortDesc:"If this Pokemon eats a Berry, it will eat that Berry again at the end of the next turn.",desc:"If this Pokemon eats a Berry, it will eat that Berry again at the end of the next turn."},
curiousmedicine:{flags:{},name:"Curious Medicine",rating:0,num:261,shortDesc:"On switch-in, this Pokemon's allies have their stat stages reset to 0.",desc:"On switch-in, this Pokemon's allies have their stat stages reset to 0."},
cursedbody:{flags:{},name:"Cursed Body",rating:2,num:130,desc:"If this Pokemon is hit by an attack, there is a 30% chance that move gets disabled unless one of the attacker's moves is already disabled.",shortDesc:"If this Pokemon is hit by an attack, there is a 30% chance that move gets disabled."},
cutecharm:{flags:{},name:"Cute Charm",rating:0.5,num:56,desc:"There is a 30% chance a Pokemon making contact with this Pokemon will become infatuated if it is of the opposite gender.",shortDesc:"30% chance of infatuating Pokemon of the opposite gender if they make contact."},
damp:{flags:{breakable:1},name:"Damp",rating:0.5,num:6,desc:"While this Pokemon is active, Explosion, Mind Blown, Misty Explosion, Self-Destruct, and the Aftermath Ability are prevented from having an effect.",shortDesc:"Prevents Explosion/Mind Blown/Misty Explosion/Self-Destruct/Aftermath while active."},
dancer:{flags:{},name:"Dancer",rating:1.5,num:216,desc:"After another Pokemon uses a dance move, this Pokemon uses the same move. The copied move is subject to all effects that can prevent a move from being executed. A move used through this Ability cannot be copied again by other Pokemon with this Ability.",shortDesc:"After another Pokemon uses a dance move, this Pokemon uses the same move."},
darkaura:{onAnyBasePowerPriority:20,flags:{},name:"Dark Aura",rating:3,num:186,desc:"While this Pokemon is active, the power of Dark-type moves used by active Pokemon is multiplied by 1.33.",shortDesc:"While this Pokemon is active, a Dark move used by any Pokemon has 1.33x power."},
darkdecree:{onStart(pokemon) {
            this.add("-activate", pokemon, "ability: Dark Decree");
            const fallen = Math.min(pokemon.side.totalFainted, 5);
            this.add("-start", pokemon, `fallen${fallen}`, "[silent]");
            this.effectState.fallen = fallen;
            let newabilities;
            switch (fallen) {
                case 0:
                    newabilities = "Pressure";
                    break;
                case 1:
                    newabilities = "Defiant, Pressure";
                    break;
                case 2:
                    newabilities = "Mold Breaker, Defiant, Pressure";
                    break;
                case 3:
                    newabilities = "Sheer Force, Mold Breaker, Defiant, Pressure";
                    break;
                case 4:
                    newabilities = "Dark Aura, Sheer Force, Mold Breaker, Defiant, Pressure";
                    break;
                case 5:
                    newabilities = "Soul-Heart, Dark Aura, Sheer Force, Mold Breaker, Defiant, Pressure";
                    break;
                default:
                    newabilities = "Pressure";
                    break;
            }
            if (fallen > 0) {
                this.hint(`${pokemon.name} has gained the power of: ${newabilities} to avenge its fallen allies!`);
            }
        },onAfterEachBoost(boost, target, source, effect) {
            if (this.effectState.fallen >= 1) {
                if (!source || target.isAlly(source)) {
                    return;
                }
                let statsLowered = false;
                let i;
                for (i in boost) {
                    if (boost[i] < 0) {
                        statsLowered = true;
                    }
                }
                if (statsLowered) {
                    this.boost({ atk: 2 }, target, target, null, false, true);
                }
            }
        },onModifyMove(move) {
            if (this.effectState.fallen >= 2) {
                move.ignoreAbility = true;
            }
            if (this.effectState.fallen >= 3) {
                if (move.secondaries) {
                    delete move.secondaries;
                    delete move.self;
                    if (move.id === "clangoroussoulblaze")
                        delete move.selfBoost;
                    move.hasSheerForce = true;
                }
            }
        },onDeductPP(target, source) {
            if (target.isAlly(source))
                return;
            return 1;
        },onBasePowerPriority:21,onBasePower(basePower, pokemon, target, move) {
            if (this.effectState.fallen >= 3) {
                if (move.hasSheerForce)
                    return this.chainModify([5325, 4096]);
            }
        },onAnyBasePowerPriority:20,onAnyBasePower(basePower, source, target, move) {
            if (this.effectState.fallen >= 4) {
                if (target === source ||
                    move.category === "Status" ||
                    move.type !== "Dark")
                    return;
                if (!move.auraBooster?.hasAbility("Dark Aura"))
                    move.auraBooster = this.effectState.target;
                if (move.auraBooster !== this.effectState.target)
                    return;
                return this.chainModify([move.hasAuraBreak ? 3072 : 5448, 4096]);
            }
        },onAnyFaintPriority:1,onAnyFaint() {
            if (this.effectState.fallen >= 5) {
                this.boost({ spa: 1 }, this.effectState.target);
            }
        },onEnd(pokemon) {
            this.add("-end", pokemon, `fallen${this.effectState.fallen}`, "[silent]");
        },flags:{},name:"Dark Decree",rating:4,num:-68,desc:"This ability changes based on how many fallen allies your team has. It starts as Pressure, then becomes Defiant (1), Mold Breaker (2), Sheer Force (3), Dark Aura (4), and finally Soul-Heart (5).",shortDesc:"This ability changes based on how many fallen allies you have."},
dauntlessshield:{flags:{},name:"Dauntless Shield",rating:3.5,num:235,shortDesc:"On switch-in, this Pokemon's Defense is raised by 1 stage. Once per battle.",desc:"On switch-in, this Pokemon's Defense is raised by 1 stage. Once per battle."},
dawnbreak:{onStart(source) {
            this.add("-ability", source, "Dawnbreak");
        },onEnd(source) {
            this.add("-end", source, "Dawnbreak");
        },onModifySpAPriority:6,onModifySpA(SpA, pokemon) {
            for (const ally of pokemon.adjacentAllies()) {
                if (ally.hasAbility("Moonwake")) {
                    this.hint(`${pokemon.name}'s Moonwake increased the power of the attack!`);
                    return this.chainModify(1.5);
                }
            }
        },flags:{cantsuppress:1},name:"Dawnbreak",rating:2,num:-11,shortDesc:"Nullifies items; SpA is 1.5x if a Pokemon with Moonwake is active.",desc:"Nullifies items; SpA is 1.5x if a Pokemon with Moonwake is active."},
dazzling:{flags:{breakable:1},name:"Dazzling",rating:2.5,num:219,desc:"Priority moves used by opposing Pokemon targeting this Pokemon or its allies are prevented from having an effect.",shortDesc:"This Pokemon and its allies are protected from opposing priority moves."},
deathdefiance:{onDamagePriority:-41,onDamage(damage, target, source, effect) {
            let move = this.activeMove;
            if (damage >= target.hp && effect && effect.effectType === "Move") {
                if (target.deathdefiance || target.getMoveHitData(move).typeMod > 0)
                    return;
                target.deathdefiance = true;
                this.add("-ability", target, "Death Defiance");
                return target.hp - 1;
            }
        },flags:{breakable:1},name:"Death Defiance",rating:3,num:-34,desc:"Once per battle, this Pokemon can survive a lethal damaging move. If the move is super-effective, Death Defiance will fail to activate.",shortDesc:"Survive a lethal hit once per battle; Bypassed by super-effective moves."},
defeatist:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Defeatist",rating:-1,num:129,desc:"While this Pokemon has 1/2 or less of its maximum HP, its Attack and Special Attack are halved.",shortDesc:"While this Pokemon has 1/2 or less of its max HP, its Attack and Sp. Atk are halved."},
defiant:{flags:{},name:"Defiant",rating:3,num:128,desc:"This Pokemon's Attack is raised by 2 stages for each of its stat stages that is lowered by an opposing Pokemon.",shortDesc:"This Pokemon's Attack is raised by 2 for each of its stats that is lowered by a foe."},
deltastream:{flags:{},name:"Delta Stream",rating:4,num:191,desc:"On switch-in, the weather becomes Delta Stream, which removes the weaknesses of the Flying type from Flying-type Pokemon. This weather remains in effect until this Ability is no longer active for any Pokemon, or the weather is changed by the Desolate Land or Primordial Sea Abilities.",shortDesc:"On switch-in, strong winds begin until this Ability is not active in battle."},
desertspirit:{onModifyMove(move) {
            if (this.field.isWeather("sandstorm")) {
                if (move.category === "Status")
                    return;
                if (!move.flags["sound"]) {
                    move.flags["sound"] = 1;
                    move.flags["bypasssub"] = 1;
                }
            }
        },onBasePowerPriority:7,onBasePower(basePower, attacker, defender, move) {
            if (move.flags["sound"]) {
                this.debug("Desert spirit boost");
                return this.chainModify([5325, 4096]);
            }
        },onSourceModifyDamage(damage, source, target, move) {
            if (move.flags["sound"]) {
                this.debug("Desert spirit weaken");
                return this.chainModify(0.5);
            }
        },flags:{breakable:1},name:"Desert Spirit",rating:4,num:-31,desc:"This Pokemon's sound moves deal 1.3x damage and this Pokemon takes 0.5x damage from sound moves. All moves used by this Pokemon become Sound moves if the weather is Sandstorm.",shortDesc:"Sound Moves: 1.3x dealt, 0.5x taken damage. In Sandstorm: Attacks become sound."},
desolateland:{flags:{},name:"Desolate Land",rating:4.5,num:190,desc:"On switch-in, the weather becomes Desolate Land, which includes all the effects of Sunny Day and prevents damaging Water-type moves from executing. This weather remains in effect until this Ability is no longer active for any Pokemon, or the weather is changed by the Delta Stream or Primordial Sea Abilities.",shortDesc:"On switch-in, extremely harsh sunlight begins until this Ability is not active in battle."},
diamondgrove:{onStart(pokemon) {
            if (this.field.isTerrain("grassyterrain")) {
                this.add("-activate", pokemon, "ability: Diamond Grove");
            }
        },onTerrainChange(pokemon) {
            if (this.field.isTerrain("grassyterrain")) {
                this.add("-activate", pokemon, "ability: Diamond Grove");
            }
        },flags:{},name:"Diamond Grove",rating:4,num:-13,desc:"If Grassy Terrain is active, Super-effective moves used against this Pokemon deal neutral damage.",shortDesc:"In Grassy Terrain: Super-effective moves become neutral."},
direambush:{onBasePowerPriority:21,onBasePower(basePower, pokemon) {
            let boosted = true;
            for (const target of this.getAllActive()) {
                if (target === pokemon)
                    continue;
                if (!this.queue.willMove(target)) {
                    boosted = false;
                    break;
                }
            }
            if (boosted) {
                this.debug("Dire Ambush boost");
                return this.chainModify([5325, 4096]);
            }
        },flags:{},name:"Dire Ambush",rating:3,num:-18,shortDesc:"If this Pokemon goes first, the power of it's moves are increased by 30%.",desc:"If this Pokemon goes first, the power of it's moves are increased by 30%."},
disguise:{onDamagePriority:1,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1,breakable:1,notransform:1},name:"Disguise",rating:3.5,num:209,desc:"If this Pokemon is a Mimikyu, the first hit it takes in battle deals 0 neutral damage. Its disguise is then broken, it changes to Busted Form, and it loses 1/8 of its max HP. Confusion damage also breaks the disguise.",shortDesc:"(Mimikyu only) The first hit it takes is blocked, and it takes 1/8 HP damage instead."},
download:{flags:{},name:"Download",rating:3.5,num:88,desc:"On switch-in, this Pokemon's Attack or Special Attack is raised by 1 stage based on the weaker combined defensive stat of all opposing Pokemon. Attack is raised if their Defense is lower, and Special Attack is raised if their Special Defense is the same or lower.",shortDesc:"On switch-in, Attack or Sp. Atk is raised 1 stage based on the foes' weaker Defense."},
draconic:{onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Dragon" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Draconic boost");
                return this.chainModify(1.5);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === "Dragon" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Draconic boost");
                return this.chainModify(1.5);
            }
        },flags:{},name:"Draconic",rating:2,num:-55,shortDesc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Dragon attacks.",desc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Dragon attacks."},
dragonize:{isNonstandard:"Future",onModifyTypePriority:-1,onModifyType(move, pokemon) {
            const noModifyType = [
                'judgment', 'multiattack', 'naturalgift', 'revelationdance', 'technoblast', 'terrainpulse', 'weatherball',
            ];
            if (move.type === 'Normal' && (!noModifyType.includes(move.id) || this.activeMove?.isMax) &&
                !(move.isZ && move.category !== 'Status') && !(move.name === 'Tera Blast' && pokemon.terastallized)) {
                move.type = 'Dragon';
                move.typeChangerBoosted = this.effect;
            }
        },onBasePowerPriority:23,onBasePower(basePower, pokemon, target, move) {
            if (move.typeChangerBoosted === this.effect)
                return this.chainModify([4915, 4096]);
        },flags:{},name:"Dragonize",rating:4,num:312,desc:"This Pokemon's Normal-type moves become Dragon-type moves and have their power multiplied by 1.2. This effect comes after other effects that change a move's type, but before Ion Deluge and Electrify's effects.",shortDesc:"This Pokemon's Normal-type moves become Dragon type and have 1.2x power."},
dragonsmaw:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Dragon's Maw",rating:3.5,num:263,shortDesc:"This Pokemon's offensive stat is multiplied by 1.5 while using a Dragon-type attack.",desc:"This Pokemon's offensive stat is multiplied by 1.5 while using a Dragon-type attack."},
drizzle:{flags:{},name:"Drizzle",rating:4,num:2,shortDesc:"On switch-in, this Pokemon summons Rain Dance.",desc:"On switch-in, this Pokemon summons Rain Dance."},
drought:{flags:{},name:"Drought",rating:4,num:70,shortDesc:"On switch-in, this Pokemon summons Sunny Day.",desc:"On switch-in, this Pokemon summons Sunny Day."},
dryskin:{onSourceBasePowerPriority:17,flags:{breakable:1},name:"Dry Skin",rating:3,num:87,desc:"This Pokemon is immune to Water-type moves and restores 1/4 of its maximum HP, rounded down, when hit by a Water-type move. The power of Fire-type moves is multiplied by 1.25 when used on this Pokemon. At the end of each turn, this Pokemon restores 1/8 of its maximum HP, rounded down, if the weather is Rain Dance, and loses 1/8 of its maximum HP, rounded down, if the weather is Sunny Day. The weather effects are prevented if this Pokemon is holding a Utility Umbrella.",shortDesc:"This Pokemon is healed 1/4 by Water, 1/8 by Rain; is hurt 1.25x by Fire, 1/8 by Sun."},
earlybird:{flags:{},name:"Early Bird",rating:1.5,num:48,shortDesc:"This Pokemon's sleep counter drops by 2 instead of 1.",desc:"This Pokemon's sleep counter drops by 2 instead of 1."},
eartheater:{flags:{breakable:1},name:"Earth Eater",rating:3.5,num:297,desc:"This Pokemon is immune to Ground-type moves and restores 1/4 of its maximum HP, rounded down, when hit by a Ground-type move.",shortDesc:"This Pokemon heals 1/4 of its max HP when hit by Ground moves; Ground immunity."},
eelevate:{onSourceAfterFaint(length, target, source, effect) {
            if (effect && effect.effectType === 'Move') {
                const bestStat = source.getBestStat(true, true);
                this.boost({ [bestStat]: length }, source);
            }
        },flags:{breakable:1},name:"Eelevate",rating:4,num:313},
effectspore:{flags:{},name:"Effect Spore",rating:2,num:27,desc:"30% chance a Pokemon making contact with this Pokemon will be poisoned, paralyzed, or fall asleep.",shortDesc:"30% chance of poison/paralysis/sleep on others making contact with this Pokemon."},
electricsurge:{flags:{},name:"Electric Surge",rating:4,num:226,shortDesc:"On switch-in, this Pokemon summons Electric Terrain.",desc:"On switch-in, this Pokemon summons Electric Terrain."},
electromorphosis:{onDamagingHitOrder:1,flags:{},name:"Electromorphosis",rating:3,num:280,shortDesc:"This Pokemon gains the Charge effect when it takes a hit from an attack.",desc:"This Pokemon gains the Charge effect when it takes a hit from an attack."},
embodyaspectcornerstone:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Embody Aspect (Cornerstone)",rating:3.5,num:304,shortDesc:"On switch-in, this Pokemon's Defense is raised by 1 stage.",desc:"On switch-in, this Pokemon's Defense is raised by 1 stage."},
embodyaspecthearthflame:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Embody Aspect (Hearthflame)",rating:3.5,num:303,shortDesc:"On switch-in, this Pokemon's Attack is raised by 1 stage.",desc:"On switch-in, this Pokemon's Attack is raised by 1 stage."},
embodyaspectstormpeak:{onStart(pokemon) {
            if (pokemon.baseSpecies.name === "Ogerpon-Stormpeak-Tera" &&
                pokemon.terastallized &&
                this.effectState.embodied !== pokemon.previouslySwitchedIn) {
                this.effectState.embodied = pokemon.previouslySwitchedIn;
                this.boost({ spe: 1 }, pokemon);
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Embody Aspect (Stormpeak)",rating:3.5,num:303,shortDesc:"On switch-in, this Pokemon's Speed is raised by 1 stage.",desc:"On switch-in, this Pokemon's Speed is raised by 1 stage."},
embodyaspectteal:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Embody Aspect (Teal)",rating:3.5,num:301,shortDesc:"On switch-in, this Pokemon's Speed is raised by 1 stage.",desc:"On switch-in, this Pokemon's Speed is raised by 1 stage."},
embodyaspectwellspring:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Embody Aspect (Wellspring)",rating:3.5,num:302,shortDesc:"On switch-in, this Pokemon's Special Defense is raised by 1 stage.",desc:"On switch-in, this Pokemon's Special Defense is raised by 1 stage."},
emergencyexit:{flags:{},name:"Emergency Exit",rating:1,num:194,desc:"When this Pokemon has more than 1/2 its maximum HP and takes damage bringing it to 1/2 or less of its maximum HP, it immediately switches out to a chosen ally. This effect applies after all hits from a multi-hit move. This effect is prevented if the move had a secondary effect removed by the Sheer Force Ability. This effect applies to both direct and indirect damage, except Curse and Substitute on use, Belly Drum, Pain Split, and confusion damage.",shortDesc:"This Pokemon switches out when it reaches 1/2 or less of its maximum HP."},
eternalchime:{onStart(pokemon) {
            pokemon.abilityState.choiceLock = "";
        },onBeforeMove(pokemon, target, move) {
            if (move.isZOrMaxPowered || move.id === "struggle")
                return;
            if (pokemon.abilityState.choiceLock &&
                pokemon.abilityState.choiceLock !== move.id) {
                this.addMove("move", pokemon, move.name);
                this.attrLastMove("[still]");
                this.debug("Disabled by Eternal Chime");
                this.add("-fail", pokemon);
                return false;
            }
        },onModifyMove(move, pokemon) {
            if (pokemon.abilityState.choiceLock ||
                move.isZOrMaxPowered ||
                move.id === "struggle")
                return;
            pokemon.abilityState.choiceLock = move.id;
        },onModifySpAPriority:1,onModifySpA(spa, pokemon) {
            if (pokemon.volatiles["dynamax"])
                return;
            this.debug("Eternal Chime Spatk Boost");
            return this.chainModify(1.5);
        },onDisableMove(pokemon) {
            if (!pokemon.abilityState.choiceLock)
                return;
            if (pokemon.volatiles["dynamax"])
                return;
            for (const moveSlot of pokemon.moveSlots) {
                if (moveSlot.id !== pokemon.abilityState.choiceLock) {
                    pokemon.disableMove(moveSlot.id, false, this.effectState.sourceEffect);
                }
            }
        },onEnd(pokemon) {
            pokemon.abilityState.choiceLock = "";
        },flags:{},name:"Eternal Chime",rating:4.5,num:-96,desc:"When this Pokemon executes a move, it's Special Attack is multiplied by 1.5x, but it is locked into that move until it switches out, similar to Choice Specs.",shortDesc:"This Pokemon's SpAtk is 1.5x, but it can only select the first move it executes."},
evilsbane:{onTryHit(target, source, move) {
            if ((target !== source && move.type === "Dark") ||
                move.pranksterBoosted) {
                this.add("-immune", target, "[from] ability: Evils Bane");
                return null;
            }
        },flags:{breakable:1},name:"Evil's Bane",rating:3,num:-67,desc:"This Pokemon is immune to Dark-type moves and status moves that receive boosted priority from Prankster.",shortDesc:"This Pokemon is immune to Dark-type moves and Prankster moves."},
exalt:{onStart(pokemon) {
            for (const foe of pokemon.foes()) {
                if (!foe.hasType("Dragon")) {
                    if (!foe.addType("Dragon"))
                        continue;
                    this.add("-start", foe, "typechange", foe.getTypes().join("/"), "[from] ability: Exalt", "[of] " + pokemon);
                }
            }
        },flags:{},name:"Exalt",rating:3,num:-35,shortDesc:"On switch-in, the opposing Pokemon gains the Dragon type.",desc:"On switch-in, the opposing Pokemon gains the Dragon type."},
fabled:{onSourceAfterFaint(length, target, source, effect) {
            if (effect && effect.effectType === "Move") {
                this.boost({
                    atk: length,
                    def: length,
                    spa: length,
                    spd: length,
                    spe: length,
                }, source);
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Fabled",rating:5,num:-8,shortDesc:"All of this Pokemon's stats are raised when it attacks and KOs a Pokemon.",desc:"All of this Pokemon's stats are raised when it attacks and KOs a Pokemon."},
fairyaura:{onAnyBasePowerPriority:20,flags:{},name:"Fairy Aura",rating:3,num:187,desc:"While this Pokemon is active, the power of Fairy-type moves used by active Pokemon is multiplied by 1.33.",shortDesc:"While this Pokemon is active, a Fairy move used by any Pokemon has 1.33x power."},
fatalize:{onModifyTypePriority:-1,onModifyType(move, pokemon) {
            const noModifyType = [
                "judgment",
                "multiattack",
                "naturalgift",
                "revelationdance",
                "technoblast",
                "terrainpulse",
                "weatherball",
            ];
            if (move.type === "Normal" &&
                !noModifyType.includes(move.id) &&
                !(move.isZ && move.category !== "Status") &&
                !(move.name === "Tera Blast" && pokemon.terastallized)) {
                move.type = "Dark";
                move.typeChangerBoosted = this.effect;
            }
        },onBasePowerPriority:23,onBasePower(basePower, pokemon, target, move) {
            if (move.typeChangerBoosted === this.effect)
                return this.chainModify([4915, 4096]);
        },flags:{},name:"Fatalize",rating:4,num:-27,shortDesc:"Normal-type moves become Dark-type and gain 1.2x power.",desc:"Normal-type moves become Dark-type and gain 1.2x power."},
filter:{flags:{breakable:1},name:"Filter",rating:3,num:111,shortDesc:"This Pokemon receives 3/4 damage from supereffective attacks.",desc:"This Pokemon receives 3/4 damage from supereffective attacks."},
finalverdict:{onModifyDamage(damage, pokemon, target, move) {
            if (move.category === "Special" && move.type === "Psychic") {
                this.add("-activate", pokemon, "ability: Final Verdict");
                return this.chainModify(1.5);
            }
            else if (move.category === "Physical" && move.type === "Ghost") {
                this.add("-activate", pokemon, "ability: Final Verdict");
                return this.chainModify(1.5);
            }
        },onModifyMove(move) {
            if (move.category === "Status")
                return;
            const finalVerdict = this.dex.abilities.get("finalverdict");
            const afterMoveSecondarySelf = move.onAfterMoveSecondarySelf;
            move.onAfterMoveSecondarySelf = (source, target, activeMove) => {
                afterMoveSecondarySelf?.call(this, source, target, activeMove);
                for (const foe of activeMove.finalVerdictTargets ?? []) {
                    if (!foe.isActive || !foe.hp || foe.hp >= foe.maxhp / 10)
                        continue;
                    this.add("-activate", source, "ability: Final Verdict");
                    foe.faint(source, finalVerdict);
                }
            };
        },onSourceDamagingHit(damage, target, source, move) {
            if (target.isAlly(source))
                return;
            move.finalVerdictTargets ?? (move.finalVerdictTargets = []);
            if (!move.finalVerdictTargets.includes(target))
                move.finalVerdictTargets.push(target);
        },flags:{},name:"Final Verdict",rating:3,num:-6,desc:"This Pokemon's special Psychic-type and physical Ghost-type moves deal 1.5x damage. Right after this Pokemon uses a damaging move, each foe the move hit that has less than 10% of its maximum HP left faints.",shortDesc:"STAB on Spc. Psychic and Phys. Ghost moves; foes it hits faint if below 10% HP."},
firemane:{onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === 'Fire') {
                this.debug('Fire Mane boost');
                return this.chainModify(1.5);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === 'Fire') {
                this.debug('Fire Mane boost');
                return this.chainModify(1.5);
            }
        },flags:{},name:"Fire Mane",rating:3.5,num:316},
flamebody:{flags:{},name:"Flame Body",rating:2,num:49,shortDesc:"30% chance a Pokemon making contact with this Pokemon will be burned.",desc:"30% chance a Pokemon making contact with this Pokemon will be burned."},
steamforged:{onDamagePriority:1,onDamage(damage, target, source, effect) {
            if (effect.id === "brn") {
                return false;
            }
        },flags:{},name:"Steamforged",rating:4,num:-71,desc:"This Pokemon is immune to burn damage.",shortDesc:"This Pokemon is immune to burn damage."},
flareboost:{onBasePowerPriority:19,flags:{},name:"Flare Boost",rating:2,num:138,desc:"While this Pokemon is burned, the power of its special attacks is multiplied by 1.5.",shortDesc:"While this Pokemon is burned, its special attacks have 1.5x power."},
flashfire:{condition:{noCopy:true,onModifyAtkPriority:5,onModifySpAPriority:5},flags:{breakable:1},name:"Flash Fire",rating:3.5,num:18,shortDesc:"Fire immunity; hit by a Fire move: Fire Boost (1.5x Fire attacks), kept after Mega Evolving.",desc:"This Pokemon is immune to Fire-type moves. The first time it is hit by a Fire-type move, it gets the Fire Boost status: its Fire-type attacks have 1.5x power. Fire Boost stays while this Pokemon is on the field, also after it Mega Evolves."},
flowergift:{onSwitchInPriority:-2,onAllyModifyAtkPriority:3,onAllyModifySpDPriority:4,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,breakable:1},name:"Flower Gift",rating:1,num:122,desc:"If this Pokemon is a Cherrim and Sunny Day is active, it changes to Sunshine Form and the Attack and Special Defense of it and its allies are multiplied by 1.5. These effects are prevented if the Pokemon is holding a Utility Umbrella.",shortDesc:"If user is Cherrim and Sunny Day is active, it and allies' Attack and Sp. Def are 1.5x."},
flowerveil:{flags:{breakable:1},name:"Flower Veil",rating:0,num:166,desc:"Grass-type Pokemon on this Pokemon's side cannot have their stat stages lowered by other Pokemon or have a non-volatile status condition inflicted on them by other Pokemon.",shortDesc:"This side's Grass types can't have stats lowered or status inflicted by other Pokemon."},
fluffy:{flags:{breakable:1},name:"Fluffy",rating:3.5,num:218,desc:"This Pokemon receives 1/2 damage from contact moves, but double damage from Fire moves.",shortDesc:"This Pokemon takes 1/2 damage from contact moves, 2x damage from Fire moves."},
flurry:{onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Ice" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Flurry boost");
                return this.chainModify(1.5);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === "Ice" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Flurry boost");
                return this.chainModify(1.5);
            }
        },flags:{},name:"Flurry",rating:2,num:-26,shortDesc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Ice attacks.",desc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Ice attacks."},
forbiddentreat:{onDamagingHit(damage, target, source, move) {
            if (move.flags["bite"] || move.drain) {
                source.addVolatile("curse", target);
                source.addVolatile("trapped", target);
            }
        },flags:{},name:"Forbidden Treat",rating:2.5,num:-66,desc:"When this Pokemon is hit by a biting or draining move, this Pokemon applies Curse and Partial Trapping to the attacker.",shortDesc:"When hit by a biting or draining move, apply Curse and Partial Trapping"},
forecast:{onSwitchInPriority:-2,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1},name:"Forecast",rating:2,num:59,desc:"If this Pokemon is a Castform, its type changes to the current weather condition's type, except Sandstorm. This effect is prevented if this Pokemon is holding a Utility Umbrella and the weather is Rain Dance or Sunny Day.",shortDesc:"Castform's type changes to the current weather condition's type, except Sandstorm."},
forewarn:{flags:{},name:"Forewarn",rating:0.5,num:108,desc:"On switch-in, this Pokemon is alerted to the move with the highest power, at random, known by an opposing Pokemon. This effect considers OHKO moves to have 150 power, Counter, Mirror Coat, and Metal Burst to have 120 power, every other attacking move with an unspecified power to have 80 power, and non-damaging moves to have 1 power.",shortDesc:"On switch-in, this Pokemon is alerted to the foes' move with the highest power."},
friendguard:{flags:{breakable:1},name:"Friend Guard",rating:0,num:132,shortDesc:"This Pokemon's allies receive 3/4 damage from other Pokemon's attacks.",desc:"This Pokemon's allies receive 3/4 damage from other Pokemon's attacks."},
frisk:{flags:{},name:"Frisk",rating:1.5,num:119,shortDesc:"On switch-in, this Pokemon identifies the held items of all opposing Pokemon.",desc:"On switch-in, this Pokemon identifies the held items of all opposing Pokemon."},
fullmetalbody:{flags:{},name:"Full Metal Body",rating:2,num:230,shortDesc:"Prevents other Pokemon from lowering this Pokemon's stat stages.",desc:"Prevents other Pokemon from lowering this Pokemon's stat stages."},
furcoat:{onModifyDefPriority:6,flags:{breakable:1},name:"Fur Coat",rating:4,num:169,shortDesc:"This Pokemon's Defense is doubled.",desc:"This Pokemon's Defense is doubled."},
galewings:{flags:{},name:"Gale Wings",rating:1.5,num:177,shortDesc:"If this Pokemon is at full HP, its Flying-type moves have their priority increased by 1.",desc:"If this Pokemon is at full HP, its Flying-type moves have their priority increased by 1."},
galvanize:{onModifyTypePriority:-1,onBasePowerPriority:23,flags:{},name:"Galvanize",rating:4,num:206,desc:"This Pokemon's Normal-type moves become Electric-type moves and have their power multiplied by 1.2. This effect comes after other effects that change a move's type, but before Ion Deluge and Electrify's effects.",shortDesc:"This Pokemon's Normal-type moves become Electric type and have 1.2x power."},
geyser:{onModifyMove(move) {
            if (move.secondaries) {
                this.debug("doubling burn chance");
                for (const secondary of move.secondaries) {
                    if (secondary.status === "brn") {
                        if (secondary.chance)
                            secondary.chance *= 2;
                    }
                }
            }
        },onTryHit(target, source, move) {
            if (target !== source && move.type === "Water") {
                this.add("-immune", target, "[from] ability: Geyser");
                return null;
            }
        },flags:{},name:"Geyser",rating:3,num:-30,shortDesc:"Secondary effects that burn have a 2x chance to activate. Immune to Water-type moves.",desc:"Secondary effects that burn have a 2x chance to activate. Immune to Water-type moves."},
gluttony:{flags:{},name:"Gluttony",rating:1.5,num:82,desc:"When this Pokemon is holding a Berry that usually activates with 1/4 or less of its maximum HP, it is eaten at 1/2 or less of its maximum HP instead.",shortDesc:"This Pokemon eats Berries at 1/2 max HP or less instead of their usual 1/4 max HP."},
goodasgold:{flags:{breakable:1},name:"Good as Gold",rating:5,num:283,shortDesc:"This Pokemon is immune to Status moves.",desc:"This Pokemon is immune to Status moves."},
gooey:{flags:{},name:"Gooey",rating:2,num:183,shortDesc:"Pokemon making contact with this Pokemon have their Speed lowered by 1 stage.",desc:"Pokemon making contact with this Pokemon have their Speed lowered by 1 stage."},
gorillatactics:{onModifyAtkPriority:1,flags:{},name:"Gorilla Tactics",rating:4.5,num:255,desc:"This Pokemon's Attack is multiplied by 1.5, but it can only select the first move it executes. These effects are prevented while this Pokemon is Dynamaxed.",shortDesc:"This Pokemon's Attack is 1.5x, but it can only select the first move it executes."},
grasspelt:{onModifyDefPriority:6,flags:{breakable:1},name:"Grass Pelt",rating:0.5,num:179,shortDesc:"If Grassy Terrain is active, this Pokemon's Defense is multiplied by 1.5.",desc:"If Grassy Terrain is active, this Pokemon's Defense is multiplied by 1.5."},
grassysurge:{flags:{},name:"Grassy Surge",rating:4,num:229,shortDesc:"On switch-in, this Pokemon summons Grassy Terrain.",desc:"On switch-in, this Pokemon summons Grassy Terrain."},
grimneigh:{flags:{},name:"Grim Neigh",rating:3,num:265,desc:"This Pokemon's Special Attack is raised by 1 stage if it attacks and knocks out another Pokemon.",shortDesc:"This Pokemon's Sp. Atk is raised by 1 stage if it attacks and KOes another Pokemon."},
guarddog:{onDragOutPriority:1,onTryBoostPriority:2,flags:{breakable:1},name:"Guard Dog",rating:2,num:275,desc:"This Pokemon is immune to the effect of the Intimidate Ability and raises its Attack by 1 stage instead. This Pokemon cannot be forced to switch out by another Pokemon's attack or item.",shortDesc:"Immune to Intimidate. Intimidated: +1 Attack. Cannot be forced to switch out."},
guardian:{onSetStatus(status, target, source, effect) {
            if (effect?.status) {
                this.add("-immune", target, "[from] ability: Guardian");
            }
            return false;
        },onTryAddVolatile(status, target) {
            if (status.id === "yawn") {
                this.add("-immune", target, "[from] ability: Guardian");
                return null;
            }
            if (status.id === "flinch")
                return null;
        },flags:{},name:"Guardian",rating:3,num:-17,shortDesc:"Immune to status effects and flinch.",desc:"Immune to status effects and flinch."},
gulpmissile:{flags:{cantsuppress:1,notransform:1},name:"Gulp Missile",rating:2.5,num:241,desc:"If this Pokemon is a Cramorant, it changes forme when it hits a target with Surf or uses the first turn of Dive successfully. It becomes Gulping Form with an Arrokuda in its mouth if it has more than 1/2 of its maximum HP remaining, or Gorging Form with a Pikachu in its mouth if it has 1/2 or less of its maximum HP remaining. If Cramorant gets hit in Gulping or Gorging Form, it spits the Arrokuda or Pikachu at its attacker, even if it has no HP remaining. The projectile deals damage equal to 1/4 of the target's maximum HP, rounded down; this damage is blocked by the Magic Guard Ability but not by a substitute. An Arrokuda also lowers the target's Defense by 1 stage, and a Pikachu paralyzes the target. Cramorant will return to normal if it spits out a projectile, switches out, or Dynamaxes.",shortDesc:"When hit after Surf/Dive, attacker takes 1/4 max HP and -1 Defense or paralysis."},
guts:{onModifyAtkPriority:5,flags:{},name:"Guts",rating:3.5,num:62,desc:"If this Pokemon has a non-volatile status condition, its Attack is multiplied by 1.5. This Pokemon's physical attacks ignore the burn effect of halving damage.",shortDesc:"If this Pokemon is statused, its Attack is 1.5x; ignores burn halving physical damage."},
hadroncell:{onBasePower(basepower, move, pokemon, target) {
            if (this.field.isTerrain("electricterrain")) {
                return this.chainModify([5324, 4096]);
            }
        },flags:{},name:"Hadron Cell",rating:3,num:-77,shortDesc:"If Electric Terrain is active, offensive moves deal 1.3x damage.",desc:"If Electric Terrain is active, offensive moves deal 1.3x damage."},
hadronengine:{onModifySpAPriority:5,flags:{},name:"Hadron Engine",rating:4.5,num:289,shortDesc:"On switch-in, summons Electric Terrain. During Electric Terrain, Sp. Atk is 1.3333x.",desc:"On switch-in, summons Electric Terrain. During Electric Terrain, Sp. Atk is 1.3333x."},
harvest:{onResidualOrder:28,onResidualSubOrder:2,flags:{},name:"Harvest",rating:2.5,num:139,desc:"If the last item this Pokemon used is a Berry, there is a 50% chance it gets restored at the end of each turn. If Sunny Day is active, this chance is 100%.",shortDesc:"If last item used is a Berry, 50% chance to restore it each end of turn. 100% in Sun."},
healer:{onResidualOrder:5,onResidualSubOrder:3,flags:{},name:"Healer",rating:0,num:131,shortDesc:"50% chance each adjacent ally has its status cured at the end of each turn.",desc:"There is a 50% chance of curing an adjacent ally's non-volatile status condition at the end of each turn."},
heatproof:{onSourceModifyAtkPriority:6,onSourceModifySpAPriority:5,flags:{breakable:1},name:"Heatproof",rating:2,num:85,desc:"If a Pokemon uses a Fire-type attack against this Pokemon, that Pokemon's offensive stat is halved when calculating the damage to this Pokemon. This Pokemon takes half of the usual burn damage, rounded down.",shortDesc:"Fire damage against this Pokemon is dealt with 1/2 offensive stat; 1/2 burn damage."},
heavymetal:{onModifyWeightPriority:1,flags:{breakable:1},name:"Heavy Metal",rating:0,num:134,desc:"This Pokemon's weight is doubled. This effect is calculated after the effect of Autotomize, and before the effect of Float Stone.",shortDesc:"This Pokemon's weight is doubled."},
helixnebula:{flags:{},name:"Helix Nebula",rating:2,num:-1,onFaint(pokemon) {
            this.add("-message", `${pokemon.name}'s Helix Nebula left a wish behind!`);
            pokemon.side.addSlotCondition(pokemon, "wish");
        },onSwitchInPriority:32,onStart(pokemon) {
            const possibleTargets = pokemon.adjacentFoes();
            if (!possibleTargets.length)
                return;
            const target = this.sample(possibleTargets);
            const types = target.getTypes();
            if (pokemon.setType(types)) {
                this.add("-start", pokemon, "typechange", types.join("/"), "[from] ability: Helix Nebula");
                this.add("-message", `${pokemon.name}'s type changed to ${types.join("/")} due to Helix Nebula!`);
            }
            this.debug(`${types}`);
        },desc:"This Pokemon copies the opponent's type on switch in. Additionally, should this Pokemon receive a fatal direct attack from an opponent, it will use Wish before fainting.",shortDesc:"Copies opponent's type on switch in. Uses Wish if fainted by a direct attack."},
hocuspocus:{onDamagingHitOrder:1,onDamagingHit(damage, target, source, move) {
            if (move.category === "Physical" && target.item === "illusorysword" && !target.trproc) {
                this.add("-activate", target, "Hocus Pocus");
                this.field.addPseudoWeather("trickroom", target);
                target.trproc = true;
            }
        },flags:{},name:"Hocus Pocus",rating:5,num:-47,shortDesc:"Once per battle: If hit by a physical move and has Illusory Sword, sets up TR.",desc:"Once per battle: If hit by a physical move and has Illusory Sword, sets up TR."},
honeygather:{flags:{},name:"Honey Gather",rating:0,num:118,shortDesc:"No competitive use.",desc:"No competitive use."},
hospitality:{onSwitchInPriority:-2,flags:{},name:"Hospitality",rating:0,num:299,shortDesc:"On switch-in, this Pokemon restores 1/4 of its ally's maximum HP, rounded down.",desc:"On switch-in, this Pokemon restores 1/4 of its ally's maximum HP, rounded down."},
hugepower:{onModifyAtkPriority:5,flags:{},name:"Huge Power",rating:5,num:37,shortDesc:"This Pokemon's Attack is doubled.",desc:"This Pokemon's Attack is doubled."},
hungerswitch:{onResidualOrder:29,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Hunger Switch",rating:1,num:258,desc:"If this Pokemon is a Morpeko, it changes formes between its Full Belly Mode and Hangry Mode at the end of each turn.",shortDesc:"If Morpeko, it changes between Full Belly and Hangry Mode at the end of each turn."},
hustle:{onModifyAtkPriority:5,onSourceModifyAccuracyPriority:-1,flags:{},name:"Hustle",rating:3.5,num:55,desc:"This Pokemon's Attack is multiplied by 1.5 and the accuracy of its physical attacks is multiplied by 0.8.",shortDesc:"This Pokemon's Attack is 1.5x and accuracy of its physical attacks is 0.8x."},
hydration:{onResidualOrder:5,onResidualSubOrder:3,flags:{},name:"Hydration",rating:1.5,num:93,desc:"This Pokemon has its non-volatile status condition cured at the end of each turn if Rain Dance is active. This effect is prevented if this Pokemon is holding a Utility Umbrella.",shortDesc:"This Pokemon has its status cured at the end of each turn if Rain Dance is active."},
hypercutter:{flags:{breakable:1},name:"Hyper Cutter",rating:1.5,num:52,shortDesc:"Prevents other Pokemon from lowering this Pokemon's Attack stat stage.",desc:"Prevents other Pokemon from lowering this Pokemon's Attack stat stage."},
icebody:{flags:{},name:"Ice Body",rating:1,num:115,desc:"If Snow is active, this Pokemon restores 1/16 of its maximum HP, rounded down, at the end of each turn.",shortDesc:"If Snow is active, this Pokemon heals 1/16 of its max HP each turn."},
iceface:{onSwitchInPriority:-2,onDamagePriority:1,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1,breakable:1,notransform:1},name:"Ice Face",rating:3,num:248,desc:"If this Pokemon is an Eiscue, the first physical hit it takes in battle deals 0 neutral damage. Its ice face is then broken and it changes forme to Noice Face. Eiscue regains its Ice Face forme when Snow begins or when Eiscue switches in while Snow is active. Confusion damage also breaks the ice face.",shortDesc:"If Eiscue, the first physical hit it takes deals 0 damage. Effect is restored in Snow."},
icescales:{flags:{breakable:1},name:"Ice Scales",rating:4,num:246,shortDesc:"This Pokemon receives 1/2 damage from special attacks.",desc:"This Pokemon receives 1/2 damage from special attacks."},
igneous:{onSourceModifyAtkPriority:6,onSourceModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Water" || move.type === "Fire") {
                this.debug("Thick Fat weaken");
                return this.chainModify(0.5);
            }
        },onSourceModifySpAPriority:5,onSourceModifySpA(atk, attacker, defender, move) {
            if (move.type === "Water" || move.type === "Fire") {
                this.debug("Thick Fat weaken");
                return this.chainModify(0.5);
            }
        },flags:{breakable:1},name:"Igneous",rating:3,num:-19,shortDesc:"Fire-/Water-type moves used against this pokemon deal 1/2 damage.",desc:"Fire-/Water-type moves used against this pokemon deal 1/2 damage."},
illuminate:{flags:{breakable:1},name:"Illuminate",rating:0.5,num:35,desc:"Prevents other Pokemon from lowering this Pokemon's accuracy stat stage. This Pokemon ignores a target's evasiveness stat stage.",shortDesc:"This Pokemon's accuracy can't be lowered by others; ignores their evasiveness stat."},
illusion:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Illusion",rating:4.5,num:149,desc:"When this Pokemon switches in, it appears as the last unfainted Pokemon in its party until it takes direct damage from another Pokemon's attack. This Pokemon's actual level and HP are displayed instead of those of the mimicked Pokemon.",shortDesc:"This Pokemon appears as the last Pokemon in the party until it takes direct damage."},
immunity:{flags:{breakable:1},name:"Immunity",rating:2,num:17,shortDesc:"This Pokemon cannot be poisoned. Gaining this Ability while poisoned cures it.",desc:"This Pokemon cannot be poisoned. Gaining this Ability while poisoned cures it."},
imposter:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1},name:"Imposter",rating:5,num:150,desc:"On switch-in, this Pokemon Transforms into the opposing Pokemon that is facing it. If there is no Pokemon at that position, this Pokemon does not Transform.",shortDesc:"On switch-in, this Pokemon Transforms into the opposing Pokemon that is facing it."},
infiltrator:{flags:{},name:"Infiltrator",rating:2.5,num:151,desc:"This Pokemon's moves ignore substitutes and the opposing side's Reflect, Light Screen, Safeguard, Mist, and Aurora Veil.",shortDesc:"Moves ignore substitutes and foe's Reflect/Light Screen/Safeguard/Mist/Aurora Veil."},
innardsout:{onDamagingHitOrder:1,flags:{},name:"Innards Out",rating:4,num:215,desc:"If this Pokemon is knocked out with a move, that move's user loses HP equal to the amount of damage inflicted on this Pokemon.",shortDesc:"If this Pokemon is KOed with a move, that move's user loses an equal amount of HP."},
innerfocus:{flags:{breakable:1},name:"Inner Focus",rating:1,num:39,desc:"This Pokemon cannot be made to flinch. This Pokemon is immune to the effect of the Intimidate Ability.",shortDesc:"This Pokemon cannot be made to flinch. Immune to Intimidate."},
insomnia:{flags:{breakable:1},name:"Insomnia",rating:1.5,num:15,shortDesc:"This Pokemon cannot fall asleep. Gaining this Ability while asleep cures it.",desc:"This Pokemon cannot fall asleep. Gaining this Ability while asleep cures it."},
intimidate:{flags:{},name:"Intimidate",rating:3.5,num:22,desc:"On switch-in, this Pokemon lowers the Attack of opposing Pokemon by 1 stage. Pokemon with the Inner Focus, Oblivious, Own Tempo, or Scrappy Abilities and Pokemon behind a substitute are immune.",shortDesc:"On switch-in, this Pokemon lowers the Attack of opponents by 1 stage."},
intrepidsword:{flags:{},name:"Intrepid Sword",rating:4,num:234,shortDesc:"On switch-in, this Pokemon's Attack is raised by 1 stage. Once per battle.",desc:"On switch-in, this Pokemon's Attack is raised by 1 stage. Once per battle."},
ironbarbs:{onDamagingHitOrder:1,flags:{},name:"Iron Barbs",rating:2.5,num:160,desc:"Pokemon making contact with this Pokemon lose 1/8 of their maximum HP, rounded down.",shortDesc:"Pokemon making contact with this Pokemon lose 1/8 of their max HP."},
ironfist:{onBasePowerPriority:23,flags:{},name:"Iron Fist",rating:3,num:89,desc:"This Pokemon's punch-based attacks have their power multiplied by 1.2.",shortDesc:"This Pokemon's punch-based attacks have 1.2x power. Sucker Punch is not boosted."},
justified:{flags:{},name:"Justified",rating:2.5,num:154,shortDesc:"This Pokemon's Attack is raised by 1 stage after it is damaged by a Dark-type move.",desc:"This Pokemon's Attack is raised by 1 stage after it is damaged by a Dark-type move."},
keeneye:{flags:{breakable:1},name:"Keen Eye",rating:0.5,num:51,desc:"Prevents other Pokemon from lowering this Pokemon's accuracy stat stage. This Pokemon ignores a target's evasiveness stat stage.",shortDesc:"This Pokemon's accuracy can't be lowered by others; ignores their evasiveness stat."},
klutz:{onSwitchInPriority:1,flags:{},name:"Klutz",rating:-1,num:103,desc:"This Pokemon's held item has no effect. This Pokemon cannot use Fling successfully. Macho Brace, Power Anklet, Power Band, Power Belt, Power Bracer, Power Lens, and Power Weight still have their effects.",shortDesc:"This Pokemon's held item has no effect, except Macho Brace. Fling cannot be used."},
leafguard:{flags:{breakable:1},name:"Leaf Guard",rating:0.5,num:102,desc:"If Sunny Day is active, this Pokemon cannot become affected by a non-volatile status condition or Yawn, and Rest will fail for it. This effect is prevented if this Pokemon is holding a Utility Umbrella.",shortDesc:"If Sunny Day is active, this Pokemon cannot be statused and Rest will fail for it."},
levitate:{flags:{breakable:1},name:"Levitate",rating:3.5,num:26,desc:"This Pokemon is immune to Ground-type attacks and the effects of Spikes, Toxic Spikes, Sticky Web, and the Arena Trap Ability. The effects of Gravity, Ingrain, Smack Down, Thousand Arrows, and Iron Ball nullify the immunity. Thousand Arrows can hit this Pokemon as if it did not have this Ability.",shortDesc:"This Pokemon is immune to Ground; Gravity/Ingrain/Smack Down/Iron Ball nullify it."},
libero:{flags:{},name:"Libero",rating:4,num:236,desc:"This Pokemon's type changes to match the type of the move it is about to use. This effect comes after all effects that change a move's type. This effect can only happen once per switch-in, and only if this Pokemon is not Terastallized.",shortDesc:"This Pokemon's type changes to the type of the move it is using. Once per switch-in."},
lightmetal:{flags:{breakable:1},name:"Light Metal",rating:1,num:135,desc:"This Pokemon's weight is halved, rounded down to a tenth of a kilogram. This effect is calculated after the effect of Autotomize, and before the effect of Float Stone. A Pokemon's weight will not drop below 0.1 kg.",shortDesc:"This Pokemon's weight is halved."},
lightningrod:{flags:{breakable:1},name:"Lightning Rod",rating:3,num:31,desc:"This Pokemon is immune to Electric-type moves and raises its Special Attack by 1 stage when hit by an Electric-type move. If this Pokemon is not the target of a single-target Electric-type move used by another Pokemon, this Pokemon redirects that move to itself if it is within the range of that move. If multiple Pokemon could redirect with this Ability, it goes to the one with the highest Speed, or in the case of a tie to the one that has had this Ability active longer.",shortDesc:"This Pokemon draws Electric moves to itself to raise Sp. Atk by 1; Electric immunity."},
limber:{flags:{breakable:1},name:"Limber",rating:2,num:7,shortDesc:"This Pokemon cannot be paralyzed. Gaining this Ability while paralyzed cures it.",desc:"This Pokemon cannot be paralyzed. Gaining this Ability while paralyzed cures it."},
lingeringaroma:{flags:{},name:"Lingering Aroma",rating:2,num:268,desc:"Pokemon making contact with this Pokemon have their Ability changed to Lingering Aroma. Does not affect Pokemon with the As One, Battle Bond, Comatose, Disguise, Gulp Missile, Ice Face, Lingering Aroma, Multitype, Power Construct, RKS System, Schooling, Shields Down, Stance Change, Tera Shift, Zen Mode, or Zero to Hero Abilities.",shortDesc:"Making contact with this Pokemon has the attacker's Ability become Lingering Aroma."},
liquidooze:{flags:{},name:"Liquid Ooze",rating:2.5,num:64,shortDesc:"This Pokemon damages those draining HP from it for as much as they would heal.",desc:"This Pokemon damages those draining HP from it for as much as they would heal."},
liquidvoice:{onModifyTypePriority:-1,flags:{},name:"Liquid Voice",rating:1.5,num:204,desc:"This Pokemon's sound-based moves become Water-type moves. This effect comes after other effects that change a move's type, but before Ion Deluge and Electrify's effects.",shortDesc:"This Pokemon's sound-based moves become Water type."},
longreach:{flags:{},name:"Long Reach",rating:1,num:203,shortDesc:"This Pokemon's attacks do not make contact with the target.",desc:"This Pokemon's attacks do not make contact with the target."},
magicbounce:{onTryHitPriority:1,flags:{breakable:1},name:"Magic Bounce",rating:4,num:156,desc:"This Pokemon is unaffected by certain non-damaging moves directed at it and will instead use such moves against the original user. Moves reflected in this way are unable to be reflected again by this or Magic Coat's effect. Spikes, Stealth Rock, Sticky Web, and Toxic Spikes can only be reflected once per side, by the leftmost Pokemon under this or Magic Coat's effect. The Lightning Rod and Storm Drain Abilities redirect their respective moves before this Ability takes effect.",shortDesc:"This Pokemon blocks certain Status moves and bounces them back to the user."},
magicguard:{flags:{},name:"Magic Guard",rating:4,num:98,desc:"This Pokemon can only be damaged by direct attacks. Curse and Substitute on use, Belly Drum, Pain Split, Struggle recoil, and confusion damage are considered direct damage.",shortDesc:"This Pokemon can only be damaged by direct attacks."},
magician:{flags:{},name:"Magician",rating:1,num:170,desc:"If this Pokemon has no item, it steals the item off a Pokemon it hits with an attack. Does not affect Doom Desire and Future Sight. If multiple targets are hit by an attack the item is stolen from the fastest Pokemon, while considering the effect of Trick Room and prioritizing opposing Pokemon before allies.",shortDesc:"If this Pokemon has no item, it steals the item off a Pokemon it hits with an attack."},
magmaarmor:{flags:{breakable:1},name:"Magma Armor",rating:0.5,num:40,shortDesc:"This Pokemon cannot be frozen. Gaining this Ability while frozen cures it.",desc:"This Pokemon cannot be frozen. Gaining this Ability while frozen cures it."},
magnetpull:{flags:{},name:"Magnet Pull",rating:4,num:42,desc:"Prevents opposing Steel-type Pokemon from choosing to switch out, unless they are holding a Shed Shell or are a Ghost type.",shortDesc:"Prevents opposing Steel-type Pokemon from choosing to switch out."},
marvel:{onModifyMove(move, pokemon) {
            if (!pokemon.abilityState.marvelUsed) {
                if (move.category != "Status") {
                    move.willCrit = true;
                    this.add("-activate", pokemon, "ability: Marvel");
                    pokemon.abilityState.marvelUsed = true;
                }
                else {
                    pokemon.abilityState.marvelUsed = true;
                }
            }
        },onSwitchIn(pokemon) {
            pokemon.abilityState.marvelUsed = false;
        },flags:{},name:"Marvel",rating:4,num:-10,shortDesc:"This Pokemon will always critically hit on it's first turn sent out.",desc:"This Pokemon will always critically hit on it's first turn sent out."},
marvelscale:{onModifyDefPriority:6,flags:{breakable:1},name:"Marvel Scale",rating:2.5,num:63,shortDesc:"If this Pokemon has a non-volatile status condition, its Defense is multiplied by 1.5.",desc:"If this Pokemon has a non-volatile status condition, its Defense is multiplied by 1.5."},
megalauncher:{onBasePowerPriority:19,flags:{},name:"Mega Launcher",rating:3,num:178,desc:"This Pokemon's pulse moves have their power multiplied by 1.5. Heal Pulse restores 3/4 of a target's maximum HP, rounded half down.",shortDesc:"This Pokemon's pulse moves have 1.5x power. Heal Pulse heals 3/4 target's max HP."},
megasol:{isNonstandard:"Future",flags:{},name:"Mega Sol",rating:3,num:315,shortDesc:"This Pokemon's moves are used as if the effects of Sunny Day were active.",desc:"This Pokemon's moves are used as if the effects of Sunny Day were active."},
merciless:{flags:{},name:"Merciless",rating:1.5,num:196,shortDesc:"This Pokemon's attacks are critical hits if the target is poisoned.",desc:"This Pokemon's attacks are critical hits if the target is poisoned."},
mimicry:{onSwitchInPriority:-1,flags:{},name:"Mimicry",rating:0,num:250,desc:"This Pokemon's types change to match the active Terrain when this Pokemon acquires this Ability, or whenever a Terrain begins. Electric type during Electric Terrain, Grass type during Grassy Terrain, Fairy type during Misty Terrain, and Psychic type during Psychic Terrain. If this Ability is acquired without an active Terrain, or a Terrain ends, this Pokemon's types become the original types for its species.",shortDesc:"This Pokemon's types change to match the Terrain. Type reverts when Terrain ends."},
minddive:{onStart(pokemon) {
            for (const target of pokemon.foes()) {
                for (const moveSlot of target.moveSlots) {
                    const move = this.dex.moves.get(moveSlot.move);
                    if (move.category === "Status")
                        continue;
                    const moveType = move.id === "hiddenpower" ? target.hpType : move.type;
                    if ((this.dex.getImmunity(moveType, pokemon) &&
                        this.dex.getEffectiveness(moveType, pokemon) > 0) ||
                        move.ohko) {
                        this.add("-ability", pokemon, "Anticipation");
                        this.boost({ spa: 1 });
                        return;
                    }
                }
            }
        },flags:{},name:"Mind Dive",rating:2,num:-79,desc:"On switch-in, if the opposing Pokemon has a move that is super-effective against this Pokemon, this Pokemon will shudder in anticipation",shortDesc:"Shudders if the opposing Pokemon has a super-effective move and raises SpD by 1 stage."},
mindseye:{onModifyMovePriority:-5,flags:{breakable:1},name:"Mind's Eye",rating:0,num:300,desc:"This Pokemon can hit Ghost types with Normal- and Fighting-type moves. Prevents other Pokemon from lowering this Pokemon's accuracy stat stage. This Pokemon ignores a target's evasiveness stat stage.",shortDesc:"Fighting, Normal moves hit Ghost. Accuracy can't be lowered, ignores evasiveness."},
minus:{onModifySpAPriority:5,flags:{},name:"Minus",rating:0,num:58,desc:"If an active ally has this Ability or the Plus Ability, this Pokemon's Special Attack is multiplied by 1.5.",shortDesc:"If an active ally has this Ability or the Plus Ability, this Pokemon's Sp. Atk is 1.5x."},
mirage:{onSwitchIn(pokemon) {
            if (this.field.isWeather("sandstorm")) {
                if (pokemon.mirage)
                    return;
                if (pokemon.hp <= pokemon.maxhp / 4 || pokemon.maxhp === 1) {
                    this.add("-fail", pokemon, "ability: Mirage", "[weak]");
                    return this.NOT_FAIL;
                }
                pokemon.mirage = true;
                this.add("-ability", pokemon, "Mirage");
                pokemon.addVolatile("substitute");
                this.damage(pokemon.baseMaxhp / 4);
            }
        },flags:{},name:"Mirage",rating:3,num:-29,desc:"When this Pokemon switches in, if Sandstorm is the current weather, this Pokemon sets up a Substitute and loses 1/4 HP. This ability only activates once per battle.",shortDesc:"On first switch-in; If Sandstorm is active, this Pokemon puts in a Substitute."},
mirrorarmor:{flags:{breakable:1},name:"Mirror Armor",rating:2,num:240,desc:"When one of this Pokemon's stat stages would be lowered by another Pokemon, that Pokemon's stat stage is lowered instead. This effect does not happen if this Pokemon's stat stage was already -6. If the other Pokemon has a substitute, neither Pokemon has its stat stage lowered.",shortDesc:"If this Pokemon's stat stages would be lowered, the attacker's are lowered instead."},
mistysurge:{flags:{},name:"Misty Surge",rating:3.5,num:228,shortDesc:"On switch-in, this Pokemon summons Misty Terrain.",desc:"On switch-in, this Pokemon summons Misty Terrain."},
moldbreaker:{flags:{},name:"Mold Breaker",rating:3,num:104,desc:"This Pokemon's moves and their effects ignore certain Abilities of other Pokemon. The Abilities that can be negated are Armor Tail, Aroma Veil, Aura Break, Battle Armor, Big Pecks, Bulletproof, Clear Body, Contrary, Damp, Dazzling, Disguise, Dry Skin, Earth Eater, Filter, Flash Fire, Flower Gift, Flower Veil, Fluffy, Friend Guard, Fur Coat, Good as Gold, Grass Pelt, Guard Dog, Heatproof, Heavy Metal, Hyper Cutter, Ice Face, Ice Scales, Illuminate, Immunity, Inner Focus, Insomnia, Keen Eye, Leaf Guard, Levitate, Light Metal, Lightning Rod, Limber, Magic Bounce, Magma Armor, Marvel Scale, Mind's Eye, Mirror Armor, Motor Drive, Multiscale, Oblivious, Overcoat, Own Tempo, Pastel Veil, Punk Rock, Purifying Salt, Queenly Majesty, Sand Veil, Sap Sipper, Shell Armor, Shield Dust, Simple, Snow Cloak, Solid Rock, Soundproof, Sticky Hold, Storm Drain, Sturdy, Suction Cups, Sweet Veil, Tangled Feet, Telepathy, Tera Shell, Thermal Exchange, Thick Fat, Unaware, Vital Spirit, Volt Absorb, Water Absorb, Water Bubble, Water Veil, Well-Baked Body, White Smoke, Wind Rider, Wonder Guard, and Wonder Skin. This affects every other Pokemon on the field, whether or not it is a target of this Pokemon's move, and whether or not their Ability is beneficial to this Pokemon.",shortDesc:"This Pokemon's moves and their effects ignore the Abilities of other Pokemon."},
monarchspole:{onModifyMove(move) {
            delete move.flags["contact"];
        },onSourceAfterFaint(length, target, source, effect) {
            if (effect && effect.effectType === "Move") {
                this.boost({ spe: length }, source);
            }
        },flags:{},name:"Monarch's Pole",rating:2,num:-28,shortDesc:"+1 Speed when KOing a Pokemon.",desc:"+1 Speed when KOing a Pokemon."},
moody:{onResidualOrder:28,onResidualSubOrder:2,flags:{},name:"Moody",rating:5,num:141,desc:"This Pokemon has a random stat, other than accuracy or evasiveness, raised by 2 stages and another stat lowered by 1 stage at the end of each turn.",shortDesc:"Boosts a random stat (except accuracy/evasion) +2 and another stat -1 every turn."},
moonwake:{onSwitchInPriority:2,onSwitchIn(pokemon) {
            this.add("-ability", pokemon, "Moonwake");
            pokemon.abilityState.ending = false;
            const strongWeathers = [
                "desolateland",
                "primordialsea",
                "deltastream",
            ];
            for (const target of this.getAllActive()) {
                if (target.hasItem("Ability Shield")) {
                    this.add("-block", target, "item: Ability Shield");
                    continue;
                }
                if (target.volatiles["commanding"]) {
                    continue;
                }
                if (target.illusion) {
                    this.singleEvent("End", this.dex.abilities.get("Illusion"), target.abilityState, target, pokemon, "moonwake");
                }
                if (target.volatiles["slowstart"]) {
                    delete target.volatiles["slowstart"];
                    this.add("-end", target, "Slow Start", "[silent]");
                }
                if (strongWeathers.includes(target.getAbility().id)) {
                    this.singleEvent("End", this.dex.abilities.get(target.getAbility().id), target.abilityState, target, pokemon, "moonwake");
                }
            }
        },onEnd(source) {
            if (source.transformed)
                return;
            for (const pokemon of this.getAllActive()) {
                if (pokemon !== source && pokemon.hasAbility("Moonwake")) {
                    return;
                }
            }
            this.add("-end", source, "ability: Moonwake");
            if (source.abilityState.ending)
                return;
            source.abilityState.ending = true;
            const sortedActive = this.getAllActive();
            this.speedSort(sortedActive);
            for (const pokemon of sortedActive) {
                if (pokemon !== source) {
                    if (pokemon.getAbility().flags["cantsuppress"])
                        continue;
                    if (pokemon.hasItem("abilityshield"))
                        continue;
                    this.singleEvent("Start", pokemon.getAbility(), pokemon.abilityState, pokemon);
                    if (pokemon.ability === "gluttony") {
                        pokemon.abilityState.gluttony = false;
                    }
                }
            }
        },onModifySpDPriority:6,onModifySpD(spd, pokemon) {
            for (const ally of pokemon.adjacentAllies()) {
                if (ally.hasAbility("Dawnbreak")) {
                    this.hint(`${ally.name}'s Dawnbreak decreased the power of the attack!`);
                    return this.chainModify(1.5);
                }
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Moonwake",rating:2,num:-12,desc:"While this Pokemon is active, Abilities have no effect. This Ability activates before hazards and other Abilities take effect. Does not affect the As One, Battle Bond, Comatose, Dawnbreak, Disguise, Gulp Missile, Ice Face, Moonwake, Multitype, Neutralizing Gas, Power Construct, RKS System, Schooling, Shields Down, Stance Change, Tera Shift, Zen Mode, or Zero to Hero Abilities. If another Pokemon on this side has Dawnbreak, this Pokemon gets a 1.5x Special Defense Boost.",shortDesc:"Abilities have no effect; 1.5x SpD if a Pokemon with Dawnbreak is active."},
motordrive:{flags:{breakable:1},name:"Motor Drive",rating:3,num:78,desc:"This Pokemon is immune to Electric-type moves and raises its Speed by 1 stage when hit by an Electric-type move.",shortDesc:"This Pokemon's Speed is raised 1 stage if hit by an Electric move; Electric immunity."},
moxie:{flags:{},name:"Moxie",rating:3,num:153,desc:"This Pokemon's Attack is raised by 1 stage if it attacks and knocks out another Pokemon.",shortDesc:"This Pokemon's Attack is raised by 1 stage if it attacks and KOes another Pokemon."},
multiscale:{flags:{breakable:1},name:"Multiscale",rating:3.5,num:136,shortDesc:"If this Pokemon is at full HP, damage taken from attacks is halved.",desc:"If this Pokemon is at full HP, damage taken from attacks is halved."},
multitype:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Multitype",rating:4,num:121,shortDesc:"If this Pokemon is an Arceus, its type changes to match its held Plate.",desc:"If this Pokemon is an Arceus, its type changes to match its held Plate."},
mummy:{flags:{},name:"Mummy",rating:2,num:152,desc:"Pokemon making contact with this Pokemon have their Ability changed to Mummy. Does not affect Pokemon with the As One, Battle Bond, Comatose, Disguise, Gulp Missile, Ice Face, Multitype, Mummy, Power Construct, RKS System, Schooling, Shields Down, Stance Change, Tera Shift, Zen Mode, or Zero to Hero Abilities.",shortDesc:"Pokemon making contact with this Pokemon have their Ability changed to Mummy."},
myceliummight:{onFractionalPriorityPriority:-1,flags:{},name:"Mycelium Might",rating:2,num:298,desc:"This Pokemon's Status moves ignore certain Abilities of other Pokemon, and go last among Pokemon using the same or greater priority moves.",shortDesc:"This Pokemon's Status moves go last in their priority bracket and ignore Abilities."},
naturalcure:{flags:{},name:"Natural Cure",rating:2.5,num:30,shortDesc:"This Pokemon has its non-volatile status condition cured when it switches out.",desc:"This Pokemon has its non-volatile status condition cured when it switches out."},
neuroforce:{flags:{},name:"Neuroforce",rating:2.5,num:233,desc:"This Pokemon's attacks that are super effective against the target have their damage multiplied by 1.25.",shortDesc:"This Pokemon's attacks that are super effective against the target do 1.25x damage."},
neutralizinggas:{onSwitchInPriority:2,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Neutralizing Gas",rating:3.5,num:256,desc:"While this Pokemon is active, Abilities have no effect. This Ability activates before hazards and other Abilities take effect. Does not affect the As One, Battle Bond, Comatose, Dawnbreak, Disguise, Gulp Missile, Ice Face, Moonwake, Multitype, Neutralizing Gas, Power Construct, RKS System, Schooling, Shields Down, Stance Change, Tera Shift, Zen Mode, or Zero to Hero Abilities.",shortDesc:"While this Pokemon is active, Abilities have no effect."},
feastorfamine:{onFoeTryBoost(boost, target, source, effect) {
            if (effect?.name === "Opportunist" || effect?.name === "Mirror Herb")
                return;
            if (!this.effectState.boosts)
                this.effectState.boosts = {};
            const boostPlus = this.effectState.boosts;
            let i;
            for (i in boost) {
                if (boost[i] > 0) {
                    boostPlus[i] = (boostPlus[i] || 0) + boost[i];
                }
                const feaster = this.effectState.target;
            }
            return false;
        },onAnySwitchInPriority:-3,onAnySwitchIn() {
            if (!this.effectState.boosts)
                return;
            this.boost(this.effectState.boosts, this.effectState.target);
            delete this.effectState.boosts;
        },onAnyAfterMove() {
            if (!this.effectState.boosts)
                return;
            this.boost(this.effectState.boosts, this.effectState.target);
            delete this.effectState.boosts;
        },onResidualOrder:29,onResidual(pokemon) {
            if (!this.effectState.boosts)
                return;
            this.boost(this.effectState.boosts, this.effectState.target);
            delete this.effectState.boosts;
        },onEnd() {
            delete this.effectState.boosts;
        },flags:{},name:"Feast or Famine",rating:4,num:-99,shortDesc:"While this Pokemon is active, any stat boosts applied are immediately stolen.",desc:"While this Pokemon is active, any stat boosts applied are immediately stolen."},
noblesse:{onBasePowerPriority:7,onBasePower(basePower, attacker, defender, move) {
            if (move.type === "Water" && this.field.weather === "sunnyday") {
                this.add("-activate", attacker, "ability: Noblesse");
                return this.chainModify(8192, 4096);
            }
        },flags:{},name:"Noblesse",rating:2,num:-15,shortDesc:"This Pokemon's Water type moves do not lose power in the Sun.",desc:"This Pokemon's Water type moves do not lose power in the Sun."},
noguard:{onAnyInvulnerabilityPriority:1,flags:{},name:"No Guard",rating:4,num:99,shortDesc:"Every move used by or against this Pokemon will always hit.",desc:"Every move used by or against this Pokemon will always hit."},
normalize:{onModifyTypePriority:1,onBasePowerPriority:23,flags:{},name:"Normalize",rating:0,num:96,desc:"This Pokemon's moves are changed to be Normal type and have their power multiplied by 1.2. This effect comes before other effects that change a move's type.",shortDesc:"This Pokemon's moves are changed to be Normal type and have 1.2x power."},
oblivious:{flags:{breakable:1},name:"Oblivious",rating:1.5,num:12,desc:"This Pokemon cannot be infatuated or taunted. Gaining this Ability while infatuated or taunted cures it. This Pokemon is immune to the effect of the Intimidate Ability.",shortDesc:"This Pokemon cannot be infatuated or taunted. Immune to Intimidate."},
opportunist:{onAnySwitchInPriority:-3,onResidualOrder:29,flags:{},name:"Opportunist",rating:3,num:290,shortDesc:"When an opposing Pokemon has a stat stage raised, this Pokemon copies the effect.",desc:"When an opposing Pokemon has a stat stage raised, this Pokemon copies the effect."},
orichalcumpulse:{onModifyAtkPriority:5,flags:{},name:"Orichalcum Pulse",rating:4.5,num:288,shortDesc:"On switch-in, summons Sunny Day. During Sunny Day, Attack is 1.3333x.",desc:"On switch-in, summons Sunny Day. During Sunny Day, Attack is 1.3333x."},
orichalcumscale:{onBasePowerPriority:5,onBasePower(basepower, move, pokemon, target) {
            if (["sunnyday", "desolateland"].includes(pokemon.effectiveWeather())) {
                return this.chainModify([5324, 4096]);
            }
        },flags:{},name:"Orichalcum Scale",rating:3,num:-76,shortDesc:"If Sunny Day is active, offensive moves deal 1.3x damage.",desc:"If Sunny Day is active, offensive moves deal 1.3x damage."},
overcoat:{onTryHitPriority:1,flags:{breakable:1},name:"Overcoat",rating:2,num:142,desc:"This Pokemon is immune to powder moves, damage from Sandstorm, and the effects of Rage Powder and the Effect Spore Ability.",shortDesc:"This Pokemon is immune to powder moves, Sandstorm damage, and Effect Spore."},
overgrow:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Overgrow",rating:2,num:65,desc:"When this Pokemon has 1/3 or less of its maximum HP, rounded down, its offensive stat is multiplied by 1.5 while using a Grass-type attack.",shortDesc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Grass attacks."},
owntempo:{flags:{breakable:1},name:"Own Tempo",rating:1.5,num:20,desc:"This Pokemon cannot be confused. Gaining this Ability while confused cures it. This Pokemon is immune to the effect of the Intimidate Ability.",shortDesc:"This Pokemon cannot be confused. Immune to Intimidate."},
paragon:{onSourceAfterFaint(length, target, source, effect) {
            if (effect && effect.effectType === "Move") {
                this.boost({ spa: length }, source);
            }
        },flags:{},name:"Paragon",rating:3,num:-101,shortDesc:"This Pokemon's Sp. Atk is raised by 1 stage if it attacks and KOes another Pokemon.",desc:"This Pokemon's Sp. Atk is raised by 1 stage if it attacks and KOes another Pokemon."},
parasolprayer:{onStart(source) {
            this.field.setWeather("deltastream");
        },onAnySetWeather(target, source, weather) {
            const strongWeathers = [
                "desolateland",
                "primordialsea",
                "deltastream",
            ];
            if (this.field.getWeather().id === "deltastream" &&
                !strongWeathers.includes(weather.id))
                return false;
        },onEnd(pokemon) {
            if (this.field.weatherState.source !== pokemon)
                return;
            for (const target of this.getAllActive()) {
                if (target === pokemon)
                    continue;
                if (target.hasAbility("parasolprayer")) {
                    this.field.weatherState.source = target;
                    return;
                }
            }
            this.field.clearWeather();
        },flags:{},name:"Parasol Prayer",rating:4,num:-45,shortDesc:"On switch-in, strong winds begin until this Ability is not active in battle.",desc:"On switch-in, strong winds begin until this Ability is not active in battle."},
parentalbond:{flags:{},name:"Parental Bond",rating:4.5,num:185,desc:"This Pokemon's damaging moves become multi-hit moves that hit twice. The second hit has its damage quartered. Does not affect Doom Desire, Dragon Darts, Dynamax Cannon, Endeavor, Explosion, Final Gambit, Fling, Future Sight, Ice Ball, Rollout, Self-Destruct, any multi-hit move, any move that has multiple targets, or any two-turn move.",shortDesc:"This Pokemon's damaging moves hit twice. The second hit has its damage quartered."},
pastelveil:{flags:{breakable:1},name:"Pastel Veil",rating:2,num:257,desc:"This Pokemon and its allies cannot be poisoned. Gaining this Ability while this Pokemon or its ally is poisoned cures them. If this Ability is being ignored during an effect that causes poison, this Pokemon is cured immediately but its ally is not.",shortDesc:"This Pokemon and its allies cannot be poisoned. On switch-in, cures poisoned allies."},
performer:{onModifyPriority(priority, pokemon, target, move) {
            if (move.flags["dance"]) {
                return priority + 1;
            }
        },onModifyCritRatio(critRatio, pokemon, target, move) {
            if (move.flags["sound"]) {
                return critRatio + 1;
            }
        },onTryHit(target, source, move) {
            if (target !== source && move.flags["sound"]) {
                this.add("-immune", target, "[from] ability: Performer");
                return null;
            }
        },onAllyTryHitSide(target, source, move) {
            if (move.flags["sound"]) {
                this.add("-immune", this.effectState.target, "[from] ability: Performer");
            }
        },flags:{},name:"Performer",rating:2.5,num:-60,desc:"This Pokemon is immune from sound moves from both opponents and allies. Sound moves used by this Pokemon gain increased critical hit chance, and dance moves used by this Pokemon gain increased priority.",shortDesc:"User is immune to sound moves; Sound moves: +1 crit ratio; Dance moves: +1 priority."},
perishbody:{flags:{},name:"Perish Body",rating:1,num:253,desc:"Making contact with this Pokemon starts the Perish Song effect for it and the attacker. This effect does not happen for this Pokemon if the attacker already has a perish count.",shortDesc:"Making contact with this Pokemon starts the Perish Song effect for it and the attacker."},
pickpocket:{flags:{},name:"Pickpocket",rating:1,num:124,desc:"If this Pokemon has no item and is hit by a contact move, it steals the attacker's item. This effect applies after all hits from a multi-hit move. This effect is prevented if the move had a secondary effect removed by the Sheer Force Ability.",shortDesc:"If this Pokemon has no item and is hit by a contact move, it steals the attacker's item."},
pickup:{onResidualOrder:28,onResidualSubOrder:2,flags:{},name:"Pickup",rating:0.5,num:53,desc:"At the end of each turn, if this Pokemon is not holding an item and at least one adjacent Pokemon used an item during this turn, one of those Pokemon is selected at random and this Pokemon obtains that Pokemon's last used item. An item is not considered the last used if it was a popped Air Balloon, if the item was picked up by another Pokemon with this Ability, or if the item was lost to Bug Bite, Corrosive Gas, Covet, Incinerate, Knock Off, Pluck, or Thief. Items thrown with Fling can be picked up.",shortDesc:"If this Pokemon has no item, it finds one used by an adjacent Pokemon this turn."},
piercingdrill:{isNonstandard:"Future",onModifyMove(move) {
            if (move.flags['contact'])
                delete move.flags['protect'];
        },flags:{},name:"Piercing Drill",rating:1,num:311,shortDesc:"This Pokemon's contact moves ignore a target's protection and deal 1/4 the usual damage.",desc:"This Pokemon's contact moves ignore a target's protection and deal 1/4 the usual damage."},
pixilate:{onModifyTypePriority:-1,onBasePowerPriority:23,flags:{},name:"Pixilate",rating:4,num:182,desc:"This Pokemon's Normal-type moves become Fairy-type moves and have their power multiplied by 1.2. This effect comes after other effects that change a move's type, but before Ion Deluge and Electrify's effects.",shortDesc:"This Pokemon's Normal-type moves become Fairy type and have 1.2x power."},
planarcollapse:{onModifyMove(move, source) {
            if (move.type !== "Ground" || move.category === "Status")
                return;
            if (move.ignoreImmunity !== true && !(typeof move.ignoreImmunity === "object" && move.ignoreImmunity.Ground)) {
                move.ignoreImmunity = { ...move.ignoreImmunity, Ground: true };
                const tryImmunity = move.onTryImmunity;
                move.onTryImmunity = (target, user, activeMove) => {
                    if (target.isAlly(source) && !target.runImmunity("Ground"))
                        return false;
                    if (typeof tryImmunity !== "function")
                        return tryImmunity;
                    return tryImmunity.call(this, target, user, activeMove);
                };
            }
            const effectiveness = move.onEffectiveness;
            move.onEffectiveness = (typeMod, target, type, activeMove) => {
                if (target && !target.isAlly(source) && !target.isGrounded()) {
                    return type === target.getTypes()[0] ? -1 : 0;
                }
                return effectiveness?.call(this, typeMod, target, type, activeMove);
            };
        },onSourceDamagingHit(damage, target, source, move) {
            if (move.type !== "Ground" || move.category === "Status" || target.isAlly(source))
                return;
            target.addVolatile("smackdown", source, move);
        },flags:{},name:"Planar Collapse",rating:4,num:-16,desc:"This Pokemon's damaging Ground-type moves can hit ungrounded foes. Against a foe that is ungrounded before the hit, the move is not very effective whatever the foe's types, and the foe is smacked down so it becomes grounded. Grounded foes use normal type effectiveness. Allies keep their Ground immunity.",shortDesc:"Ground moves smack down ungrounded foes and are not very effective on them."},
plus:{onModifySpAPriority:5,flags:{},name:"Plus",rating:0,num:57,desc:"If an active ally has this Ability or the Minus Ability, this Pokemon's Special Attack is multiplied by 1.5.",shortDesc:"If an active ally has this Ability or the Minus Ability, this Pokemon's Sp. Atk is 1.5x."},
poisonheal:{onDamagePriority:1,flags:{},name:"Poison Heal",rating:4,num:90,desc:"If this Pokemon is poisoned, it restores 1/8 of its maximum HP, rounded down, at the end of each turn instead of losing HP.",shortDesc:"This Pokemon is healed by 1/8 of its max HP each turn when poisoned; no HP loss."},
poisonpoint:{flags:{},name:"Poison Point",rating:1.5,num:38,shortDesc:"30% chance a Pokemon making contact with this Pokemon will be poisoned.",desc:"30% chance a Pokemon making contact with this Pokemon will be poisoned."},
poisonpuppeteer:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Poison Puppeteer",rating:3,num:310,desc:"If this Pokemon is a Pecharunt and poisons or badly poisons a target, the target also becomes confused.",shortDesc:"Pecharunt: If this Pokemon poisons a target, the target also becomes confused."},
poisontouch:{flags:{},name:"Poison Touch",rating:2,num:143,desc:"This Pokemon's contact moves have a 30% chance of poisoning. This effect comes after a move's inherent secondary effect chance.",shortDesc:"This Pokemon's contact moves have a 30% chance of poisoning."},
powerconstruct:{onResidualOrder:29,name:"Power Construct",rating:5,num:211,desc:"If this Pokemon is a Zygarde in its 10% or 50% Forme, it changes to Complete Forme when it has 1/2 or less of its maximum HP at the end of the turn.",shortDesc:"If Zygarde 10%/50%, changes to Complete if at 1/2 max HP or less at end of turn."},
powerofalchemy:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1},name:"Power of Alchemy",rating:0,num:223,desc:"This Pokemon copies the Ability of an ally that faints. Abilities that cannot be copied are As One, Battle Bond, Comatose, Commander, Disguise, Embody Aspect, Flower Gift, Forecast, Hunger Switch, Ice Face, Illusion, Imposter, Multitype, Neutralizing Gas, Poison Puppeteer, Power Construct, Power of Alchemy, Protosynthesis, Quark Drive, Receiver, RKS System, Schooling, Shields Down, Stance Change, Tera Shell, Tera Shift, Teraform Zero, Trace, Wonder Guard, Zen Mode, and Zero to Hero.",shortDesc:"This Pokemon copies the Ability of an ally that faints."},
powerspot:{onAllyBasePowerPriority:22,flags:{},name:"Power Spot",rating:0,num:249,desc:"This Pokemon's allies have the power of their moves multiplied by 1.3. This affects Doom Desire and Future Sight, even if the user is not on the field.",shortDesc:"This Pokemon's allies have the power of their moves multiplied by 1.3."},
prankster:{flags:{},name:"Prankster",rating:4,num:158,desc:"This Pokemon's non-damaging moves have their priority increased by 1. Opposing Dark-type Pokemon are immune to these moves, and any move called by these moves, if the resulting user of the move has this Ability.",shortDesc:"This Pokemon's Status moves have priority raised by 1, but Dark types are immune."},
precedence:{onBasePowerPriority:7,onBasePower(basePower, attacker, defender, move) {
            if (move.priority > 0.1) {
                this.debug("Precedence boost");
                return this.chainModify([5325, 4096]);
            }
        },flags:{},name:"Precedence",rating:2.5,num:-59,shortDesc:"Priority moves used by this pokemon deal 30% more damage.",desc:"Priority moves used by this pokemon deal 30% more damage."},
pressure:{flags:{},name:"Pressure",rating:2.5,num:46,desc:"If this Pokemon is the target of an opposing Pokemon's move, that move loses one additional PP. Imprison, Snatch, and Tera Blast also lose one additional PP when used by an opposing Pokemon, but Sticky Web does not.",shortDesc:"If this Pokemon is the target of a foe's move, that move loses one additional PP."},
primordialsea:{flags:{},name:"Primordial Sea",rating:4.5,num:189,desc:"On switch-in, the weather becomes Primordial Sea, which includes all the effects of Rain Dance and prevents damaging Fire-type moves from executing. This weather remains in effect until this Ability is no longer active for any Pokemon, or the weather is changed by the Delta Stream or Desolate Land Abilities.",shortDesc:"On switch-in, heavy rain begins until this Ability is not active in battle."},
prismarmor:{flags:{},name:"Prism Armor",rating:3,num:232,shortDesc:"This Pokemon receives 3/4 damage from supereffective attacks.",desc:"This Pokemon receives 3/4 damage from supereffective attacks."},
propellertail:{onModifyMovePriority:1,flags:{},name:"Propeller Tail",rating:0,num:239,shortDesc:"This Pokemon's moves cannot be redirected to a different target by any effect.",desc:"This Pokemon's moves cannot be redirected to a different target by any effect."},
protean:{flags:{},name:"Protean",rating:4,num:168,desc:"This Pokemon's type changes to match the type of the move it is about to use. This effect comes after all effects that change a move's type. This effect can only happen once per switch-in, and only if this Pokemon is not Terastallized.",shortDesc:"This Pokemon's type changes to the type of the move it is using. Once per switch-in."},
prospect:{onAfterMove(source, target, move) {
            if (move.flags['futuremove'] && !source.abilityState?.prospect) {
                source.abilityState.prospect = true;
                this.boost({ spd: 1 }, source);
            }
        },onResidual(target, source, effect) {
            const possibleTargets = target.adjacentFoes();
            if (!possibleTargets.length)
                return;
            const foe = this.sample(possibleTargets);
            if (!foe.side.slotConditions[foe.position]["futuremove"] && target.abilityState?.prospect) {
                target.abilityState.prospect = false;
            }
        },flags:{},name:"Prospect",rating:2,num:-52,shortDesc:"When a Future Move is used successfully, the user's SpDef is increased by one stage.",desc:"When a Future Move is used successfully, the user's SpDef is increased by one stage."},
protosynthesis:{onSwitchInPriority:-2,condition:{noCopy:true,onModifyAtkPriority:5,onModifyDefPriority:6,onModifySpAPriority:5,onModifySpDPriority:6},flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Protosynthesis",rating:3,num:281,desc:"If Sunny Day is active or this Pokemon uses a held Booster Energy, this Pokemon's highest stat is multiplied by 1.3, or by 1.5 if the highest stat is Speed. Stat stage changes are considered at the time this Ability activates. If multiple stats are tied, Attack, Defense, Special Attack, Special Defense, and Speed are prioritized in that order. If this effect was started by Sunny Day, a held Booster Energy will not activate and the effect ends when Sunny Day is no longer active. If this effect was started by a held Booster Energy, it ends when this Pokemon is no longer active.",shortDesc:"Sunny Day active or Booster Energy used: highest stat is 1.3x, or 1.5x if Speed."},
prowler:{onSourceAfterFaint(pokemon, target, source, effect) {
            if (effect && effect.effectType === "Move") {
                this.heal(Math.round(source.baseMaxhp / 3), source);
            }
        },flags:{},name:"Prowler",rating:2.5,num:-20,shortDesc:"This Pokemon heals 1/3rd of its health when it knocks out a Pokemon.",desc:"This Pokemon heals 1/3rd of its health when it knocks out a Pokemon."},
psychicsurge:{flags:{},name:"Psychic Surge",rating:4,num:227,shortDesc:"On switch-in, this Pokemon summons Psychic Terrain.",desc:"On switch-in, this Pokemon summons Psychic Terrain."},
punkrock:{onBasePowerPriority:7,flags:{breakable:1},name:"Punk Rock",rating:3.5,num:244,desc:"This Pokemon's sound-based moves have their power multiplied by 1.3. This Pokemon takes halved damage from sound-based moves.",shortDesc:"This Pokemon receives 1/2 damage from sound moves. Its own have 1.3x power."},
pureguise:{onModifyDamage(damage, pokemon, target, move) {
            if (pokemon.hp >= pokemon.maxhp) {
                this.debug("Pure Guise boost");
                return this.chainModify(1.3);
            }
        },name:"Pure Guise",rating:3,num:-48,shortDesc:"This Pokemon deals 1.3x damage while at full HP.",desc:"This Pokemon deals 1.3x damage while at full HP."},
purepower:{onModifyAtkPriority:5,flags:{},name:"Pure Power",rating:5,num:74,shortDesc:"This Pokemon's Attack is doubled.",desc:"This Pokemon's Attack is doubled."},
purifyingsalt:{onSourceModifyAtkPriority:6,onSourceModifySpAPriority:5,flags:{breakable:1},name:"Purifying Salt",rating:4,num:272,desc:"This Pokemon cannot become affected by a non-volatile status condition or Yawn. If a Pokemon uses a Ghost-type attack against this Pokemon, that Pokemon's offensive stat is halved when calculating the damage to this Pokemon.",shortDesc:"Ghost damage to this Pokemon dealt with a halved offensive stat; can't be statused."},
purranormal:{onStart(pokemon) {
            if (pokemon.hp >= pokemon.maxhp / 2) {
                this.add("-activate", pokemon, "ability: Purranormal");
                const alliesWithUser = pokemon.side.pokemon;
                let teamSize = 0;
                const allTypes = [];
                const monoCounter = {};
                for (const ally of alliesWithUser) {
                    for (const type of ally.types) {
                        allTypes.push(type);
                    }
                    teamSize += 1;
                }
                allTypes.forEach((occurance) => {
                    if (monoCounter[occurance]) {
                        monoCounter[occurance] += 1;
                    }
                    else {
                        monoCounter[occurance] = 1;
                    }
                });
                const monoCounterResult = Math.max(...Object.values(monoCounter));
                if (monoCounterResult === teamSize) {
                    pokemon.abilityState.monotype = true;
                }
                const uniqueTypes = [];
                for (const ally of alliesWithUser) {
                    this.debug(`${ally.name}: ${ally.types.join("/")}`);
                    for (const type of ally.types) {
                        if (!uniqueTypes.includes(type)) {
                            uniqueTypes.push(type);
                        }
                    }
                }
                const typeCount = uniqueTypes.length;
                this.hint(uniqueTypes.join("/"));
                this.hint(`${typeCount} unique types`);
                pokemon.abilityState.typeCount = typeCount;
                if (pokemon.abilityState.monotype === true) {
                    this.hint(`${pokemon.name}'s Monotype boosted Purranormal increased its Special Attack and Speed!`);
                }
                else if (pokemon.storedStats["spa"] >= pokemon.storedStats["spe"]) {
                    this.hint(`${pokemon.name}'s Purranormal increased its Special Attack`);
                }
                else {
                    this.hint(`${pokemon.name}'s Purranormal increased its Speed`);
                }
            }
        },onModifySpA(spa, source, target, move) {
            if (source.hp >= source.maxhp / 2) {
                if (source.storedStats["spa"] >= source.storedStats["spe"] ||
                    source.abilityState.monotype === true) {
                    const typeCount = source.abilityState?.typeCount;
                    if (source.abilityState.monotype === true) {
                        this.debug("MONOTYPE SPECIAL ATTACK");
                        return this.chainModify([5336, 4096]);
                    }
                    switch (typeCount) {
                        case 1:
                            return this.chainModify([4219, 4096]);
                        case 2:
                            return this.chainModify([4343, 4096]);
                        case 3:
                            return this.chainModify([4467, 4096]);
                        case 4:
                            return this.chainModify([4591, 4096]);
                        case 5:
                            return this.chainModify([4715, 4096]);
                        case 6:
                            return this.chainModify([4839, 4096]);
                        case 7:
                            return this.chainModify([4963, 4096]);
                        case 8:
                            return this.chainModify([5088, 4096]);
                        case 9:
                            return this.chainModify([5212, 4096]);
                        case 10:
                            return this.chainModify([5336, 4096]);
                        default:
                            return this.chainModify([5336, 4096]);
                    }
                }
            }
        },onModifySpe(spe, pokemon) {
            if (pokemon.hp >= pokemon.maxhp / 2) {
                if (pokemon.storedStats["spe"] > pokemon.storedStats["spa"] ||
                    pokemon.abilityState.monotype === true) {
                    const typeCount = pokemon.abilityState?.typeCount;
                    if (pokemon.abilityState.monotype === true) {
                        this.debug("MONOTYPE SPEED");
                        return this.chainModify([6157, 4096]);
                    }
                    switch (typeCount) {
                        case 1:
                            return this.chainModify([4300, 4096]);
                        case 2:
                            return this.chainModify([4507, 4096]);
                        case 3:
                            return this.chainModify([4713, 4096]);
                        case 4:
                            return this.chainModify([4919, 4096]);
                        case 5:
                            return this.chainModify([5125, 4096]);
                        case 6:
                            return this.chainModify([5331, 4096]);
                        case 7:
                            return this.chainModify([5538, 4096]);
                        case 8:
                            return this.chainModify([5744, 4096]);
                        case 9:
                            return this.chainModify([5951, 4096]);
                        case 10:
                            return this.chainModify([6157, 4096]);
                        default:
                            return this.chainModify([6157, 4096]);
                    }
                }
            }
        },onResidual(pokemon) {
            if (pokemon.hp < pokemon.maxhp / 2) {
                this.hint(`${pokemon.name} is too weak to use its Purranormal ability.`);
            }
        },flags:{},name:"Purranormal",rating:4,num:-44,desc:"This pokemon's Spatk or Speed is boosted depending which is higher, the more unique types on the pokemon's team the higher the boost. Monotype teams get max boosts.",shortDesc:"Gives Spatk or Speed boost depending on team composition. Inactive below 50% HP."},
pyroclastic:{onModifyMovePriority:-1,onModifyMove(move) {
            if (move.type === "Rock" && move.category != "Status") {
                if (!move.secondaries)
                    move.secondaries = [];
                for (const secondary of move.secondaries) {
                    if (secondary.status === "brn")
                        return;
                }
                move.secondaries.push({
                    chance: 30,
                    status: "brn",
                });
            }
        },onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Rock") {
                this.debug("Pyroclastic boost");
                return this.chainModify(1.3);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === "Rock") {
                this.debug("Pyroclastic boost");
                return this.chainModify(1.3);
            }
        },flags:{},name:"Pyroclastic",rating:2,num:-5,shortDesc:"Pokemon's Rock-type moves are 1.3x stronger and can burn.",desc:"Pokemon's Rock-type moves are 1.3x stronger and can burn."},
quarkdrive:{onSwitchInPriority:-2,condition:{noCopy:true,onModifyAtkPriority:5,onModifyDefPriority:6,onModifySpAPriority:5,onModifySpDPriority:6},flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,notransform:1},name:"Quark Drive",rating:3,num:282,desc:"If Electric Terrain is active or this Pokemon uses a held Booster Energy, this Pokemon's highest stat is multiplied by 1.3, or by 1.5 if the highest stat is Speed. Stat stage changes are considered at the time this Ability activates. If multiple stats are tied, Attack, Defense, Special Attack, Special Defense, and Speed are prioritized in that order. If this effect was started by Electric Terrain, a held Booster Energy will not activate and the effect ends when Electric Terrain is no longer active. If this effect was started by a held Booster Energy, it ends when this Pokemon is no longer active.",shortDesc:"Electric Terrain active or Booster Energy used: highest stat is 1.3x, or 1.5x if Speed."},
queenlymajesty:{flags:{breakable:1},name:"Queenly Majesty",rating:2.5,num:214,desc:"Priority moves used by opposing Pokemon targeting this Pokemon or its allies are prevented from having an effect.",shortDesc:"This Pokemon and its allies are protected from opposing priority moves."},
quickdraw:{onFractionalPriorityPriority:-1,flags:{},name:"Quick Draw",rating:2.5,num:259,shortDesc:"This Pokemon has a 30% chance to move first in its priority bracket with attacking moves.",desc:"This Pokemon has a 30% chance to move first in its priority bracket with attacking moves."},
quickfeet:{flags:{},name:"Quick Feet",rating:2.5,num:95,desc:"If this Pokemon has a non-volatile status condition, its Speed is multiplied by 1.5. This Pokemon ignores the paralysis effect of halving Speed.",shortDesc:"If this Pokemon is statused, its Speed is 1.5x; ignores Speed drop from paralysis."},
quickwit:{onModifyPriorityPriority:30,onModifyPriority(priority, source, target, move) {
            if (move.basePower <= 60 && move.basePower > 0) {
                this.debug("Quick Wit boost");
                return priority + 1;
            }
        },flags:{},name:"Quick Wit",rating:3,num:-58,shortDesc:"Moves with less than 60 Base Power gain +1 priority.",desc:"Moves with less than 60 Base Power gain +1 priority."},
ragnarok:{onModifyMovePriority:-1,onModifyMove(move) {
            if (move.multihit &&
                Array.isArray(move.multihit) &&
                move.multihit.length) {
                move.multihit = [3, 5];
            }
            if (move.multiaccuracy) {
                delete move.multiaccuracy;
            }
        },flags:{},name:"Ragnarok",rating:3,num:-46,shortDesc:"Multi-hit moves always hit at least 3 times.",desc:"Multi-hit moves always hit at least 3 times."},
raindish:{flags:{},name:"Rain Dish",rating:1.5,num:44,desc:"If Rain Dance is active, this Pokemon restores 1/16 of its maximum HP, rounded down, at the end of each turn. This effect is prevented if this Pokemon is holding a Utility Umbrella.",shortDesc:"If Rain Dance is active, this Pokemon heals 1/16 of its max HP each turn."},
rattled:{flags:{},name:"Rattled",rating:1,num:155,desc:"This Pokemon's Speed is raised by 1 stage if hit by a Bug-, Dark-, or Ghost-type attack, or if an opposing Pokemon affected this Pokemon with the Intimidate Ability.",shortDesc:"Speed is raised 1 stage if hit by a Bug-, Dark-, or Ghost-type attack, or Intimidated."},
receiver:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1},name:"Receiver",rating:0,num:222,desc:"This Pokemon copies the Ability of an ally that faints. Abilities that cannot be copied are As One, Battle Bond, Comatose, Commander, Disguise, Embody Aspect, Flower Gift, Forecast, Hunger Switch, Ice Face, Illusion, Imposter, Multitype, Neutralizing Gas, Poison Puppeteer, Power Construct, Power of Alchemy, Protosynthesis, Quark Drive, Receiver, RKS System, Schooling, Shields Down, Stance Change, Tera Shell, Tera Shift, Teraform Zero, Trace, Wonder Guard, Zen Mode, and Zero to Hero.",shortDesc:"This Pokemon copies the Ability of an ally that faints."},
reckless:{onBasePowerPriority:23,flags:{},name:"Reckless",rating:3,num:120,desc:"This Pokemon's attacks with recoil or crash damage have their power multiplied by 1.2. Does not affect Struggle.",shortDesc:"This Pokemon's attacks with recoil or crash damage have 1.2x power; not Struggle."},
refrigerate:{onModifyTypePriority:-1,onBasePowerPriority:23,flags:{},name:"Refrigerate",rating:4,num:174,desc:"This Pokemon's Normal-type moves become Ice-type moves and have their power multiplied by 1.2. This effect comes after other effects that change a move's type, but before Ion Deluge and Electrify's effects.",shortDesc:"This Pokemon's Normal-type moves become Ice type and have 1.2x power."},
regenerator:{flags:{},name:"Regenerator",rating:4.5,num:144,shortDesc:"This Pokemon restores 1/3 of its maximum HP, rounded down, when it switches out.",desc:"This Pokemon restores 1/3 of its maximum HP, rounded down, when it switches out."},
renegade:{onTryHit(source, target, move) {
            if (!source.abilityState.renegade)
                source.abilityState.renegade = 0;
            if (source !== target &&
                move.type === "Dark" &&
                move.category !== "Status") {
                if (source.abilityState.renegade >= 5)
                    return;
                source.abilityState.renegade += 1;
            }
        },onModifyDamage(relayVar, source, target, move) {
            const renegadeCounter = source.abilityState?.renegade ?? 0;
            switch (renegadeCounter) {
                case 1:
                    return this.chainModify(4915, 4096);
                case 2:
                    return this.chainModify(5734, 4096);
                case 3:
                    return this.chainModify(6553, 4096);
                case 4:
                    return this.chainModify(7372, 4096);
                case 5:
                    return this.chainModify(2);
                default:
                    return;
            }
        },flags:{breakable:1},name:"Renegade",rating:4,num:-73,shortDesc:"Each time the user is hit by a dark type move, power of its moves is raised by 20%.",desc:"Each time the user is hit by a dark type move, power of its moves is raised by 20%."},
resolute:{onTryAddVolatile(status, pokemon) {
            if (status.id === "flinch" || status.id === "taunt") {
                this.add("-immune", pokemon, "[from] ability: Resolute");
                return null;
            }
        },flags:{breakable:1},name:"Resolute",rating:3,num:-102,desc:"This Pokemon is immune to flinching and being taunted.",shortDesc:"This Pokemon is immune to flinching and being taunted."},
ripen:{onSourceModifyDamagePriority:-1,onTryEatItemPriority:-1,flags:{},name:"Ripen",rating:2,num:247,desc:"When this Pokemon eats certain Berries, the effects are doubled. Berries that restore HP or PP have the amount doubled, Berries that raise stat stages have the amount doubled, Berries that halve damage taken quarter it instead, and a Jaboca Berry or Rowap Berry has the attacker lose 1/4 of its maximum HP, rounded down.",shortDesc:"When this Pokemon eats certain Berries, the effects are doubled."},
rivalry:{onBasePowerPriority:24,flags:{},name:"Rivalry",rating:0,num:79,desc:"This Pokemon's attacks have their power multiplied by 1.25 against targets of the same gender or multiplied by 0.75 against targets of the opposite gender. There is no modifier if either this Pokemon or the target is genderless.",shortDesc:"This Pokemon's attacks do 1.25x on same gender targets; 0.75x on opposite gender."},
rkssystem:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"RKS System",rating:4,num:225,shortDesc:"If this Pokemon is a Silvally, its type changes to match its held Memory.",desc:"If this Pokemon is a Silvally, its type changes to match its held Memory."},
rockhead:{flags:{},name:"Rock Head",rating:3,num:69,desc:"This Pokemon does not take recoil damage, except Struggle. Does not affect Life Orb damage or crash damage.",shortDesc:"This Pokemon does not take recoil damage besides Struggle/Life Orb/crash damage."},
rockypayload:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Rocky Payload",rating:3.5,num:276,shortDesc:"This Pokemon's offensive stat is multiplied by 1.5 while using a Rock-type attack.",desc:"This Pokemon's offensive stat is multiplied by 1.5 while using a Rock-type attack."},
roughskin:{onDamagingHitOrder:1,flags:{},name:"Rough Skin",rating:2.5,num:24,desc:"Pokemon making contact with this Pokemon lose 1/8 of their maximum HP, rounded down.",shortDesc:"Pokemon making contact with this Pokemon lose 1/8 of their max HP."},
runaway:{flags:{},name:"Run Away",rating:0,num:50,shortDesc:"No competitive use.",desc:"No competitive use."},
sandforce:{onBasePowerPriority:21,flags:{},name:"Sand Force",rating:2,num:159,desc:"If Sandstorm is active, this Pokemon's Ground-, Rock-, and Steel-type attacks have their power multiplied by 1.3. This Pokemon takes no damage from Sandstorm.",shortDesc:"This Pokemon's Ground/Rock/Steel attacks do 1.3x in Sandstorm; immunity to it."},
sacredbody:{onDamagingHit(damage, target, source, move) {
            if (this.checkMoveMakesContact(move, source, target)) {
                if (!source.volatiles["sacredbody"]) {
                    source.addVolatile("sacredbody");
                    this.add("-activate", source, "ability: Sacred Body");
                }
                if (!target.volatiles["sacredbody"]) {
                    target.addVolatile("sacredbody");
                    this.add("-activate", target, "ability: Sacred Body");
                }
            }
        },condition:{duration:4,onEnd(target) {
                this.add("-end", target, "ability: Sacred Body");
                this.heal(target.baseMaxhp);
            }},flags:{breakable:1},name:"Sacred Body",rating:1,num:-91,desc:"When this Pokemon is hit by a contact move, this Pokemon and its attacker will be fully healed after 3 turns have passed. This effect will not activate if the recipient switches out.",shortDesc:"On contact: Both Pokemon are healed to full after 3 turns."},
sanddweller:{onWeather(target, source, effect) {
            if (target.hasItem("utilityumbrella"))
                return;
            if (effect.id === "sandstorm") {
                this.heal(target.baseMaxhp / 16);
            }
        },flags:{},name:"Sand Dweller",rating:1.5,num:-78,shortDesc:"This Pokemon heals 1/16th of its health each turn if Sandstorm is active.",desc:"This Pokemon heals 1/16th of its health each turn if Sandstorm is active."},
sandrush:{flags:{},name:"Sand Rush",rating:3,num:146,desc:"If Sandstorm is active, this Pokemon's Speed is doubled. This Pokemon takes no damage from Sandstorm.",shortDesc:"If Sandstorm is active, this Pokemon's Speed is doubled; immunity to Sandstorm."},
sandspit:{flags:{},name:"Sand Spit",rating:1,num:245,shortDesc:"When this Pokemon is hit by an attack, the effect of Sandstorm begins.",desc:"When this Pokemon is hit by an attack, the effect of Sandstorm begins."},
sandstream:{flags:{},name:"Sand Stream",rating:4,num:45,shortDesc:"On switch-in, this Pokemon summons Sandstorm.",desc:"On switch-in, this Pokemon summons Sandstorm."},
sandveil:{onModifyAccuracyPriority:-1,flags:{breakable:1},name:"Sand Veil",rating:1.5,num:8,desc:"If Sandstorm is active, the accuracy of moves used against this Pokemon is multiplied by 0.8. This Pokemon takes no damage from Sandstorm.",shortDesc:"If Sandstorm is active, this Pokemon's evasiveness is 1.25x; immunity to Sandstorm."},
sapsipper:{onTryHitPriority:1,flags:{breakable:1},name:"Sap Sipper",rating:3,num:157,desc:"This Pokemon is immune to Grass-type moves and raises its Attack by 1 stage when hit by a Grass-type move.",shortDesc:"This Pokemon's Attack is raised 1 stage if hit by a Grass move; Grass immunity."},
schooling:{onSwitchInPriority:-1,onResidualOrder:29,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Schooling",rating:3,num:208,desc:"On switch-in, if this Pokemon is a Wishiwashi that is level 20 or above and has more than 1/4 of its maximum HP left, it changes to School Form. If it is in School Form and its HP drops to 1/4 of its maximum HP or less, it changes to Solo Form at the end of the turn. If it is in Solo Form and its HP is greater than 1/4 its maximum HP at the end of the turn, it changes to School Form.",shortDesc:"If user is Wishiwashi, changes to School Form if it has > 1/4 max HP, else Solo Form."},
scrappy:{onModifyMovePriority:-5,flags:{},name:"Scrappy",rating:3,num:113,desc:"This Pokemon can hit Ghost types with Normal- and Fighting-type moves. This Pokemon is immune to the effect of the Intimidate Ability.",shortDesc:"Fighting, Normal moves hit Ghost. Immune to Intimidate."},
screencleaner:{flags:{},name:"Screen Cleaner",rating:2,num:251,shortDesc:"On switch-in, the effects of Aurora Veil, Light Screen, and Reflect end for both sides.",desc:"On switch-in, the effects of Aurora Veil, Light Screen, and Reflect end for both sides."},
seedsower:{flags:{},name:"Seed Sower",rating:2.5,num:269,shortDesc:"When this Pokemon is hit by an attack, the effect of Grassy Terrain begins.",desc:"When this Pokemon is hit by an attack, the effect of Grassy Terrain begins."},
serenegrace:{onModifyMovePriority:-2,flags:{},name:"Serene Grace",rating:3.5,num:32,desc:"This Pokemon's moves have their secondary effect chance doubled. This effect stacks with the Rainbow effect, except for secondary effects that cause the target to flinch.",shortDesc:"This Pokemon's moves have their secondary effect chance doubled."},
shadowshield:{flags:{},name:"Shadow Shield",rating:3.5,num:231,shortDesc:"If this Pokemon is at full HP, damage taken from attacks is halved.",desc:"If this Pokemon is at full HP, damage taken from attacks is halved."},
shadowtag:{flags:{},name:"Shadow Tag",rating:5,num:23,desc:"Prevents opposing Pokemon from choosing to switch out, unless they are holding a Shed Shell, are a Ghost type, or also have this Ability.",shortDesc:"Prevents foes from choosing to switch unless they also have this Ability."},
shapeshift:{onAfterMega(pokemon) {
            if (pokemon.illusion) {
                this.singleEvent("End", this.dex.abilities.get("Illusion"), pokemon.abilityState, pokemon, pokemon, "Shapeshift");
            }
        },onAfterMove(source, target, move) {
            if (move.id === "bittermalice") {
                if (target && !target.fainted && !source.transformed) {
                    source.transformInto(target);
                    this.add("-activate", source, "ability: Shapeshift");
                    this.add("-message", `${source.name} transformed into ${target.name} thanks to Shapeshift!`);
                    const targetsability = target.getAbility().name;
                    this.add("-ability", source, targetsability);
                }
                else {
                    this.add("-message", `${source.name} failed to shapeshift into ${target.name}.`);
                }
            }
        },flags:{},name:"Shapeshift",rating:0,num:-40,shortDesc:"This Pokemon transforms into the opposing pokemon when using Bitter Malice.",desc:"This Pokemon transforms into the opposing pokemon when using Bitter Malice."},
sharpness:{onBasePowerPriority:19,flags:{},name:"Sharpness",rating:3.5,num:292,shortDesc:"This Pokemon's slicing moves have their power multiplied by 1.5.",desc:"This Pokemon's slicing moves have their power multiplied by 1.5."},
shedskin:{onResidualOrder:5,onResidualSubOrder:3,flags:{},name:"Shed Skin",rating:3,num:61,desc:"This Pokemon has a 33% chance to have its non-volatile status condition cured at the end of each turn.",shortDesc:"This Pokemon has a 33% chance to have its status cured at the end of each turn."},
monarch:{onResidualOrder:5,onResidualSubOrder:3,onResidual(pokemon) {
            if (pokemon.hp >= pokemon.maxhp && pokemon.status) {
                this.debug("monarch");
                this.add("-activate", pokemon, "ability: Monarch");
                pokemon.cureStatus();
            }
        },flags:{},name:"Monarch",rating:1.5,num:-23,shortDesc:"If this Pokemon has 100% HP, its status is cured at the end of the turn.",desc:"If this Pokemon has 100% HP, its status is cured at the end of the turn."},
sheerforce:{onBasePowerPriority:21,flags:{},name:"Sheer Force",rating:3.5,num:125,desc:"This Pokemon's attacks with secondary effects have their power multiplied by 1.3, but the secondary effects are removed. If a secondary effect was removed, it also removes the user's Life Orb recoil and Shell Bell recovery, and prevents the target's Anger Shell, Berserk, Color Change, Emergency Exit, Pickpocket, Wimp Out, Red Card, Eject Button, Kee Berry, and Maranga Berry from activating.",shortDesc:"This Pokemon's attacks with secondary effects have 1.3x power; nullifies the effects."},
shellarmor:{onCriticalHit:false,flags:{breakable:1},name:"Shell Armor",rating:1,num:75,shortDesc:"This Pokemon cannot be struck by a critical hit.",desc:"This Pokemon cannot be struck by a critical hit."},
shelteredslumber:{onSwitchInPriority:-1,onStart(pokemon) {
            if (pokemon.baseSpecies.baseSpecies !== "Polfeegeist" ||
                pokemon.transformed)
                return;
            if (pokemon.status === "slp") {
                if (pokemon.species.forme !== "Slumber") {
                    pokemon.formeChange("Polfeegeist-Slumber");
                }
            }
            else {
                if (pokemon.species.forme === "Slumber") {
                    pokemon.formeChange(pokemon.set.species);
                }
            }
        },onResidualOrder:29,onResidual(pokemon) {
            if (pokemon.baseSpecies.baseSpecies !== "Polfeegeist" ||
                pokemon.transformed)
                return;
            if (pokemon.status === "slp") {
                if (pokemon.species.forme !== "Slumber") {
                    pokemon.formeChange("Polfeegeist-Slumber");
                }
            }
            else {
                if (pokemon.species.forme === "Slumber") {
                    pokemon.formeChange(pokemon.set.species);
                }
            }
        },onModifyDefPriority:5,onModifyDef(def, pokemon) {
            if (pokemon.status === "slp") {
                return this.chainModify(1.5);
            }
        },flags:{},name:"Sheltered Slumber",rating:3,num:-62,desc:"When Polfeegeist falls asleep, its defense is raised by 50%, and it transforms into Polfeegeist-Slumber, a Steel/Ghost type.",shortDesc:"When asleep: Defense increased by 50%, transforms into Polfeegeist-Slumber."},
shielddust:{flags:{breakable:1},name:"Shield Dust",rating:2,num:19,desc:"This Pokemon is not affected by the secondary effect of another Pokemon's attack. Attacks with secondary effects that are prevented include those with a chance (even 100%) to paralyze, sleep, freeze, burn, poison, confuse, cause this Pokemon to flinch, cause this Pokemon's stat stages to be lowered, as well as Anchor Shot, Eerie Spell, Fling, Psychic Noise, Salt Cure, Spirit Shackle, Syrup Bomb, and Throat Chop. The effect of Sparkling Aria is prevented if this Pokemon is the only target. Secondary effects added by King's Rock, Razor Fang, and the Poison Touch, Stench, and Toxic Chain Abilities are also prevented against this Pokemon.",shortDesc:"This Pokemon is not affected by the secondary effect of another Pokemon's attack."},
shieldsdown:{onSwitchInPriority:-1,onResidualOrder:29,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Shields Down",rating:3,num:197,desc:"If this Pokemon is a Minior, it changes to its Core forme if it has 1/2 or less of its maximum HP, and changes to Meteor Form if it has more than 1/2 its maximum HP. This check is done on switch-in and at the end of each turn. While in its Meteor Form, it cannot become affected by a non-volatile status condition or Yawn.",shortDesc:"If Minior, switch-in/end of turn it changes to Core at 1/2 max HP or less, else Meteor."},
simple:{flags:{breakable:1},name:"Simple",rating:4,num:86,shortDesc:"When one of this Pokemon's stat stages is raised or lowered, the amount is doubled.",desc:"When one of this Pokemon's stat stages is raised or lowered, the amount is doubled."},
skilllink:{flags:{},name:"Skill Link",rating:3,num:92,desc:"This Pokemon's multi-hit attacks always hit the maximum number of times. Triple Kick and Triple Axel do not check accuracy for the second and third hits.",shortDesc:"This Pokemon's multi-hit attacks always hit the maximum number of times."},
slowstart:{onResidualOrder:28,onResidualSubOrder:2,onModifyAtkPriority:5,flags:{},name:"Slow Start",rating:-1,num:112,shortDesc:"On switch-in, this Pokemon's Attack and Speed are halved for 5 turns.",desc:"On switch-in, this Pokemon's Attack and Speed are halved for 5 turns."},
slushrush:{flags:{},name:"Slush Rush",rating:3,num:202,shortDesc:"If Snow is active, this Pokemon's Speed is doubled.",desc:"If Snow is active, this Pokemon's Speed is doubled."},
sniper:{flags:{},name:"Sniper",rating:2,num:97,shortDesc:"If this Pokemon strikes with a critical hit, the damage is multiplied by 1.5.",desc:"If this Pokemon strikes with a critical hit, the damage is multiplied by 1.5."},
snowcloak:{onModifyAccuracyPriority:-1,flags:{breakable:1},name:"Snow Cloak",rating:1.5,num:81,desc:"If Snow is active, the accuracy of moves used against this Pokemon is multiplied by 0.8.",shortDesc:"If Snow is active, this Pokemon's evasiveness is 1.25x."},
snowwarning:{flags:{},name:"Snow Warning",rating:4,num:117,shortDesc:"On switch-in, this Pokemon summons Snow.",desc:"On switch-in, this Pokemon summons Snow."},
spectreonslaught:{onPrepareHit(source, target, move) {
            if (move.name === "Night Shade" ||
                move.category === "Status" ||
                move.multihit ||
                move.flags["noparentalbond"] ||
                move.flags["charge"] ||
                move.flags["futuremove"] ||
                move.spreadHit ||
                move.isZ ||
                move.isMax)
                return;
            move.multihit = 4;
            move.multihitType = "spectreonslaught";
        },onSourceModifySecondaries(secondaries, target, source, move) {
            if (move.multihitType === "spectreonslaught" && move.hit > 1) {
                return [];
            }
        },flags:{},name:"Spectre Onslaught",rating:3,num:-39,desc:"This Pokemon's Damaging moves strike 4 times, the three subsequent strikes dealing 7.5% of the original hit's damage. Secondary effects do not apply, and Night Shade does not activate this ability.",shortDesc:"Damaging moves strike 4 times. The three strikes after the first do 7.5% damage."},
solarpower:{onModifySpAPriority:5,flags:{},name:"Solar Power",rating:2,num:94,desc:"If Sunny Day is active, this Pokemon's Special Attack is multiplied by 1.5 and it loses 1/8 of its maximum HP, rounded down, at the end of each turn. These effects are prevented if the Pokemon is holding a Utility Umbrella.",shortDesc:"If Sunny Day is active, this Pokemon's Sp. Atk is 1.5x; loses 1/8 max HP per turn."},
solidrock:{flags:{breakable:1},name:"Solid Rock",rating:3,num:116,shortDesc:"This Pokemon receives 3/4 damage from supereffective attacks.",desc:"This Pokemon receives 3/4 damage from supereffective attacks."},
soulheart:{onAnyFaintPriority:1,flags:{},name:"Soul-Heart",rating:3.5,num:220,shortDesc:"This Pokemon's Special Attack is raised by 1 stage when another Pokemon faints.",desc:"This Pokemon's Special Attack is raised by 1 stage when another Pokemon faints."},
soundproof:{flags:{breakable:1},name:"Soundproof",rating:2,num:43,shortDesc:"This Pokemon is immune to sound-based moves, unless it used the move.",desc:"This Pokemon is immune to sound-based moves, unless it used the move."},
speedboost:{onResidualOrder:28,onResidualSubOrder:2,flags:{},name:"Speed Boost",rating:4.5,num:3,desc:"This Pokemon's Speed is raised by 1 stage at the end of each full turn it has been on the field.",shortDesc:"This Pokemon's Speed is raised 1 stage at the end of each full turn on the field."},
spicyspray:{isNonstandard:"Future",onDamagingHit(damage, target, source, move) {
            source.trySetStatus('brn', target);
        },flags:{},name:"Spicy Spray",rating:3,num:318,shortDesc:"If this Pokemon is hit by an attack, the attacker becomes burned.",desc:"If this Pokemon is hit by an attack, the attacker becomes burned."},
stakeout:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Stakeout",rating:4.5,num:198,shortDesc:"This Pokemon's offensive stat is doubled against a target that switched in this turn.",desc:"This Pokemon's offensive stat is doubled against a target that switched in this turn."},
stall:{onFractionalPriority:-0.1,flags:{},name:"Stall",rating:-1,num:100,shortDesc:"This Pokemon moves last among Pokemon using the same or greater priority moves.",desc:"This Pokemon moves last among Pokemon using the same or greater priority moves."},
stalwart:{onModifyMovePriority:1,flags:{},name:"Stalwart",rating:0,num:242,shortDesc:"This Pokemon's moves ignore redirection and the target's substitute.",desc:"This Pokemon's moves cannot be redirected to a different target by any effect, and they ignore the target's substitute."},
stamina:{flags:{},name:"Stamina",rating:4,num:192,shortDesc:"This Pokemon's Defense is raised by 1 stage after it is damaged by a move.",desc:"This Pokemon's Defense is raised by 1 stage after it is damaged by a move."},
stancechange:{onModifyMovePriority:1,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Stance Change",rating:4,num:176,desc:"If this Pokemon is an Aegislash, it changes to Blade Forme before using an attacking move, and changes to Shield Forme before using King's Shield.",shortDesc:"If Aegislash, changes Forme to Blade before attacks and Shield before King's Shield."},
static:{flags:{},name:"Static",rating:2,num:9,shortDesc:"30% chance a Pokemon making contact with this Pokemon will be paralyzed.",desc:"30% chance a Pokemon making contact with this Pokemon will be paralyzed."},
steadfast:{flags:{},name:"Steadfast",rating:1,num:80,shortDesc:"If this Pokemon flinches, its Speed is raised by 1 stage.",desc:"If this Pokemon flinches, its Speed is raised by 1 stage."},
steamengine:{flags:{},name:"Steam Engine",rating:2,num:243,desc:"This Pokemon's Speed is raised by 6 stages after it is damaged by a Fire- or Water-type move.",shortDesc:"This Pokemon's Speed is raised by 6 stages after it is damaged by Fire/Water moves."},
steelworker:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Steelworker",rating:3.5,num:200,shortDesc:"This Pokemon's offensive stat is multiplied by 1.5 while using a Steel-type attack.",desc:"This Pokemon's offensive stat is multiplied by 1.5 while using a Steel-type attack."},
steelyspirit:{onAllyBasePowerPriority:22,flags:{},name:"Steely Spirit",rating:3.5,num:252,desc:"This Pokemon and its allies' Steel-type moves have their power multiplied by 1.5. This affects Doom Desire even if the user is not on the field.",shortDesc:"This Pokemon and its allies' Steel-type moves have their power multiplied by 1.5."},
stench:{onModifyMovePriority:-1,flags:{},name:"Stench",rating:0.5,num:1,desc:"This Pokemon's attacks without a chance to make the target flinch gain a 10% chance to make the target flinch.",shortDesc:"This Pokemon's attacks without a chance to flinch gain a 10% chance to flinch."},
stickyhold:{flags:{breakable:1},name:"Sticky Hold",rating:1.5,num:60,desc:"This Pokemon cannot lose its held item due to another Pokemon's Ability or attack, unless the attack knocks out this Pokemon. A Sticky Barb will be transferred to other Pokemon regardless of this Ability.",shortDesc:"This Pokemon cannot lose its held item due to another Pokemon's Ability or attack."},
stoneheart:{onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Rock") {
                this.debug("Stoneheart boost");
                return this.chainModify(1.5);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === "Rock") {
                this.debug("Stoneheart boost");
                return this.chainModify(1.5);
            }
        },flags:{},name:"Stoneheart",rating:4,num:-56,shortDesc:"This Pokemon's Rock-type moves deal 1.5x damage.",desc:"This Pokemon's Rock-type moves deal 1.5x damage."},
stormdrain:{flags:{breakable:1},name:"Storm Drain",rating:3,num:114,desc:"This Pokemon is immune to Water-type moves and raises its Special Attack by 1 stage when hit by a Water-type move. If this Pokemon is not the target of a single-target Water-type move used by another Pokemon, this Pokemon redirects that move to itself if it is within the range of that move. If multiple Pokemon could redirect with this Ability, it goes to the one with the highest Speed, or in the case of a tie to the one that has had this Ability active longer.",shortDesc:"This Pokemon draws Water moves to itself to raise Sp. Atk by 1; Water immunity."},
strongjaw:{onBasePowerPriority:19,flags:{},name:"Strong Jaw",rating:3.5,num:173,desc:"This Pokemon's bite-based attacks have their power multiplied by 1.5.",shortDesc:"This Pokemon's bite-based attacks have 1.5x power. Bug Bite is not boosted."},
strongpsyche:{onModifySpAPriority:5,onModifySpA(spa) {
            return this.chainModify(2);
        },flags:{},name:"Strong Psyche",rating:4,num:-53,shortDesc:"This Pokemon's Special Attack is doubled.",desc:"This Pokemon's Special Attack is doubled."},
sturdy:{onDamagePriority:-30,flags:{breakable:1},name:"Sturdy",rating:3,num:5,desc:"If this Pokemon is at full HP, it survives one hit with at least 1 HP. OHKO moves fail when used against this Pokemon.",shortDesc:"If this Pokemon is at full HP, it survives one hit with at least 1 HP. Immune to OHKO."},
suctioncups:{onDragOutPriority:1,flags:{breakable:1},name:"Suction Cups",rating:1,num:21,shortDesc:"This Pokemon cannot be forced to switch out by another Pokemon's attack or item.",desc:"This Pokemon cannot be forced to switch out by another Pokemon's attack or item."},
superluck:{flags:{},name:"Super Luck",rating:1.5,num:105,shortDesc:"This Pokemon's critical hit ratio is raised by 1 stage.",desc:"This Pokemon's critical hit ratio is raised by 1 stage."},
supersweetsyrup:{flags:{},name:"Supersweet Syrup",rating:1.5,num:306,shortDesc:"On switch-in, this Pokemon lowers the evasiveness of opponents 1 stage. Once per battle.",desc:"On switch-in, this Pokemon lowers the evasiveness of opponents 1 stage. Once per battle."},
supremeoverlord:{onBasePowerPriority:21,flags:{},name:"Supreme Overlord",rating:4,num:293,desc:"This Pokemon's moves have their power multiplied by 1+(X*0.1), where X is the total number of times any Pokemon has fainted on the user's side when this Ability became active, and X cannot be greater than 5.",shortDesc:"This Pokemon's moves have 10% more power for each fainted ally, up to 5 allies."},
surge:{onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Electric" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Surge boost");
                return this.chainModify(1.5);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === "Electric" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Surge boost");
                return this.chainModify(1.5);
            }
        },flags:{},name:"Surge",rating:2,num:-21,shortDesc:"If this Pokemon has 1/3rd or less HP, Electric-type moves have 1.5x power.",desc:"If this Pokemon has 1/3rd or less HP, Electric-type moves have 1.5x power."},
surgedeluge:{onStart(pokemon) {
            if (this.field.isTerrain("electricterrain") &&
                !pokemon.abilityState.surgedelugeActive) {
                pokemon.abilityState.surgedelugeActive = true;
                this.boost({ spd: 1 }, pokemon);
                pokemon.addVolatile("charge");
            }
        },onTerrainChange(pokemon) {
            if (this.field.isTerrain("electricterrain") &&
                !pokemon.abilityState.surgedelugeActive) {
                pokemon.abilityState.surgedelugeActive = true;
                this.boost({ spd: 1 }, pokemon);
                pokemon.addVolatile("charge");
            }
            else if (!this.field.isTerrain("electricterrain") &&
                pokemon.abilityState.surgedelugeActive) {
                pokemon.abilityState.surgedelugeActive = false;
                pokemon.removeVolatile("charge");
            }
        },onResidual(pokemon) {
            if (this.field.isTerrain("electricterrain")) {
                pokemon.addVolatile("charge");
            }
        },onEnd(pokemon) {
            pokemon.abilityState.surgedelugeActive = false;
        },flags:{},name:"Surge Deluge",rating:4,num:-54,shortDesc:"In Electric Terrain: Gain +1 SpD, Charge status, and become ungrounded.",desc:"In Electric Terrain: Gain +1 SpD, Charge status, and become ungrounded."},
surgesurfer:{flags:{},name:"Surge Surfer",rating:3,num:207,shortDesc:"If Electric Terrain is active, this Pokemon's Speed is doubled.",desc:"If Electric Terrain is active, this Pokemon's Speed is doubled."},
swarm:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Swarm",rating:2,num:68,desc:"When this Pokemon has 1/3 or less of its maximum HP, rounded down, its offensive stat is multiplied by 1.5 while using a Bug-type attack.",shortDesc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Bug attacks."},
sweetveil:{flags:{breakable:1},name:"Sweet Veil",rating:2,num:175,desc:"This Pokemon and its allies cannot fall asleep, but those already asleep do not wake up immediately. This Pokemon and its allies cannot use Rest successfully or become affected by Yawn, and those previously affected will not fall asleep.",shortDesc:"This Pokemon and its allies cannot fall asleep; those already asleep do not wake up."},
swiftswim:{flags:{},name:"Swift Swim",rating:3,num:33,desc:"If Rain Dance is active, this Pokemon's Speed is doubled. This effect is prevented if this Pokemon is holding a Utility Umbrella.",shortDesc:"If Rain Dance is active, this Pokemon's Speed is doubled."},
swordofruin:{flags:{},name:"Sword of Ruin",rating:4.5,num:285,shortDesc:"Active Pokemon without this Ability have their Defense multiplied by 0.75.",desc:"Active Pokemon without this Ability have their Defense multiplied by 0.75."},
symbiosis:{flags:{},name:"Symbiosis",rating:0,num:180,desc:"If an ally uses its item, this Pokemon gives its item to that ally immediately. Does not activate if the ally's item was stolen or knocked off, or if the ally used an Eject Button or Eject Pack.",shortDesc:"If an ally uses its item, this Pokemon gives its item to that ally immediately."},
synchronize:{flags:{},name:"Synchronize",rating:2,num:28,desc:"If another Pokemon burns, paralyzes, poisons, or badly poisons this Pokemon, that Pokemon receives the same non-volatile status condition.",shortDesc:"If another Pokemon burns/poisons/paralyzes this Pokemon, it also gets that status."},
swordmaster:{onBasePowerPriority:19,onBasePower(basePower, attacker, defender, move) {
            if (move.flags["slicing"]) {
                this.debug("Sharpness boost");
                return this.chainModify(1.5);
            }
        },onAfterMoveSecondarySelf(source, target, move) {
            if (source &&
                source !== target &&
                move &&
                move.category !== "Status" &&
                !source.forceSwitchFlag) {
                this.damage(source.baseMaxhp / 10, source, source, this.dex.abilities.get("Swordmaster"));
            }
        },onModifySpe(spe, pokemon) {
            if (["sunnyday", "desolateland"].includes(pokemon.effectiveWeather())) {
                return this.chainModify(2);
            }
        },flags:{},name:"Swordmaster",rating:4,num:-24,desc:"Combines the effects of Chlorophyll and Sharpness, but offensive moves make the user lose 10% of its max hp.",shortDesc:"Combines the effects of Chlorophyll and Sharpness, but hurts the user on attack."},
tabletsofruin:{flags:{},name:"Tablets of Ruin",rating:4.5,num:284,shortDesc:"Active Pokemon without this Ability have their Attack multiplied by 0.75.",desc:"Active Pokemon without this Ability have their Attack multiplied by 0.75."},
tangledfeet:{onModifyAccuracyPriority:-1,flags:{breakable:1},name:"Tangled Feet",rating:1,num:77,shortDesc:"This Pokemon's evasiveness is doubled as long as it is confused.",desc:"This Pokemon's evasiveness is doubled as long as it is confused."},
tanglinghair:{flags:{},name:"Tangling Hair",rating:2,num:221,shortDesc:"Pokemon making contact with this Pokemon have their Speed lowered by 1 stage.",desc:"Pokemon making contact with this Pokemon have their Speed lowered by 1 stage."},
taproot:{onResidualOrder:5,onResidualSubOrder:4,onResidual(pokemon) {
            this.heal(pokemon.baseMaxhp / 16);
        },flags:{},name:"Taproot",rating:3,num:-64,desc:"This Pokemon heals 1/16th of it's health at the end of the turn. This effect is disabled for the rest of the battle if this Pokemon takes any super-effective damage.",shortDesc:"Heal 1/16th HP every turn, effect is lost if super-effective damage taken."},
technician:{onBasePowerPriority:30,flags:{},name:"Technician",rating:3.5,num:101,desc:"This Pokemon's moves of 60 power or less have their power multiplied by 1.5, including Struggle. This effect comes after a move's effect changes its own power.",shortDesc:"This Pokemon's moves of 60 power or less have 1.5x power, including Struggle."},
telepathy:{flags:{breakable:1},name:"Telepathy",rating:0,num:140,shortDesc:"This Pokemon does not take damage from attacks made by its allies.",desc:"This Pokemon does not take damage from attacks made by its allies."},
tempestveil:{onSourceModifyDamage(relayVar, source, target, move) {
            if (move.flags["contact"]) {
                return;
            }
            else {
                this.add("-activate", target, "ability: Tempest Veil");
                return this.chainModify([2048, 4096]);
            }
        },flags:{breakable:1},name:"Tempest Veil",rating:4,num:-75,desc:"This Pokemon takes half damage from moves that do not make contact.",shortDesc:"Moves that do not make contact deal half damage."},
teraformzero:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Teraform Zero",rating:3,num:309,shortDesc:"Terapagos: Terastallizing ends the effects of weather and terrain. Once per battle.",desc:"Terapagos: Terastallizing ends the effects of weather and terrain. Once per battle."},
terashell:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,breakable:1},name:"Tera Shell",rating:3.5,num:308,desc:"If this Pokemon is a Terapagos at full HP, the effectiveness of attacks against it is changed to 0.5 unless this Pokemon is immune to the move. Multi-hit moves retain the same effectiveness throughout the attack.",shortDesc:"Terapagos: If full HP, attacks taken have 0.5x effectiveness unless naturally immune."},
terashift:{onSwitchInPriority:2,flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1,notransform:1},name:"Tera Shift",rating:3,num:307,shortDesc:"If this Pokemon is a Terapagos, it transforms into its Terastal Form on entry.",desc:"If this Pokemon is a Terapagos, it transforms into its Terastal Form on entry."},
teravolt:{flags:{},name:"Teravolt",rating:3,num:164,desc:"This Pokemon's moves and their effects ignore certain Abilities of other Pokemon. The Abilities that can be negated are Armor Tail, Aroma Veil, Aura Break, Battle Armor, Big Pecks, Bulletproof, Clear Body, Contrary, Damp, Dazzling, Disguise, Dry Skin, Earth Eater, Filter, Flash Fire, Flower Gift, Flower Veil, Fluffy, Friend Guard, Fur Coat, Good as Gold, Grass Pelt, Guard Dog, Heatproof, Heavy Metal, Hyper Cutter, Ice Face, Ice Scales, Illuminate, Immunity, Inner Focus, Insomnia, Keen Eye, Leaf Guard, Levitate, Light Metal, Lightning Rod, Limber, Magic Bounce, Magma Armor, Marvel Scale, Mind's Eye, Mirror Armor, Motor Drive, Multiscale, Oblivious, Overcoat, Own Tempo, Pastel Veil, Punk Rock, Purifying Salt, Queenly Majesty, Sand Veil, Sap Sipper, Shell Armor, Shield Dust, Simple, Snow Cloak, Solid Rock, Soundproof, Sticky Hold, Storm Drain, Sturdy, Suction Cups, Sweet Veil, Tangled Feet, Telepathy, Tera Shell, Thermal Exchange, Thick Fat, Unaware, Vital Spirit, Volt Absorb, Water Absorb, Water Bubble, Water Veil, Well-Baked Body, White Smoke, Wind Rider, Wonder Guard, and Wonder Skin. This affects every other Pokemon on the field, whether or not it is a target of this Pokemon's move, and whether or not their Ability is beneficial to this Pokemon.",shortDesc:"This Pokemon's moves and their effects ignore the Abilities of other Pokemon."},
thermalexchange:{flags:{breakable:1},name:"Thermal Exchange",rating:2.5,num:270,desc:"This Pokemon's Attack is raised 1 stage after it is damaged by a Fire-type move. This Pokemon cannot be burned. Gaining this Ability while burned cures it.",shortDesc:"This Pokemon's Attack is raised by 1 when damaged by Fire moves; can't be burned."},
thickfat:{onSourceModifyAtkPriority:6,onSourceModifySpAPriority:5,flags:{breakable:1},name:"Thick Fat",rating:3.5,num:47,desc:"If a Pokemon uses a Fire- or Ice-type attack against this Pokemon, that Pokemon's offensive stat is halved when calculating the damage to this Pokemon.",shortDesc:"Fire-/Ice-type moves against this Pokemon deal damage with a halved offensive stat."},
tintedlens:{flags:{},name:"Tinted Lens",rating:4,num:110,shortDesc:"This Pokemon's attacks that are not very effective on a target deal double damage.",desc:"This Pokemon's attacks that are not very effective on a target deal double damage."},
torrent:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Torrent",rating:2,num:67,desc:"When this Pokemon has 1/3 or less of its maximum HP, rounded down, its offensive stat is multiplied by 1.5 while using a Water-type attack.",shortDesc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Water attacks."},
toughclaws:{onBasePowerPriority:21,flags:{},name:"Tough Claws",rating:3.5,num:181,shortDesc:"This Pokemon's contact moves have their power multiplied by 1.3.",desc:"This Pokemon's contact moves have their power multiplied by 1.3."},
toxicboost:{onBasePowerPriority:19,flags:{},name:"Toxic Boost",rating:3,num:137,shortDesc:"While this Pokemon is poisoned, its physical attacks have 2x power.",desc:"While this Pokemon is poisoned, the power of its physical attacks is multiplied by 2."},
toxicchain:{flags:{},name:"Toxic Chain",rating:4.5,num:305,desc:"This Pokemon's attacks have a 30% chance of badly poisoning. This effect comes before a move's inherent secondary effect chance.",shortDesc:"This Pokemon's attacks have a 30% chance of badly poisoning."},
toxicdebris:{flags:{},name:"Toxic Debris",rating:3.5,num:295,shortDesc:"If this Pokemon is hit by a physical attack, Toxic Spikes are set on the opposing side.",desc:"If this Pokemon is hit by a physical attack, Toxic Spikes are set on the opposing side."},
trace:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1},name:"Trace",rating:2.5,num:36,desc:"On switch-in, this Pokemon copies a random opposing Pokemon's Ability. Abilities that cannot be copied are As One, Battle Bond, Comatose, Commander, Disguise, Embody Aspect, Flower Gift, Forecast, Hunger Switch, Ice Face, Illusion, Imposter, Multitype, Neutralizing Gas, Poison Puppeteer, Power Construct, Power of Alchemy, Protosynthesis, Quark Drive, Receiver, RKS System, Schooling, Shields Down, Stance Change, Teraform Zero, Tera Shell, Tera Shift, Trace, Zen Mode, and Zero to Hero. If no opposing Pokemon has an Ability that can be copied, this Ability will activate as soon as one does.",shortDesc:"On switch-in, or when it can, this Pokemon copies a random adjacent foe's Ability."},
transistor:{onModifyAtkPriority:5,onModifySpAPriority:5,flags:{},name:"Transistor",rating:3.5,num:262,shortDesc:"This Pokemon's offensive stat is multiplied by 1.3 while using an Electric-type attack.",desc:"This Pokemon's offensive stat is multiplied by 1.3 while using an Electric-type attack."},
transience:{onModifyMove(move) {
            if (move.category === "Status")
                return;
            if (!move.drain) {
                move.drain = [1, 4];
            }
            else if (move.drain) {
                const originalDrain = move.drain;
                const finalDrain = originalDrain[0] / originalDrain[1] + 0.25;
                move.drain = [finalDrain * 4, 4];
            }
        },flags:{},name:"Transience",rating:3,num:-7,shortDesc:"The user heals 1/4th of the damage dealt to the opponent.",desc:"The user heals 1/4th of the damage dealt to the opponent."},
triage:{flags:{},name:"Triage",rating:3.5,num:205,shortDesc:"This Pokemon's healing moves have their priority increased by 3.",desc:"This Pokemon's healing moves have their priority increased by 3."},
truant:{onBeforeMovePriority:9,condition:{},flags:{},name:"Truant",rating:-1,num:54,shortDesc:"This Pokemon skips every other turn instead of using a move.",desc:"This Pokemon skips every other turn instead of using a move."},
turboblaze:{flags:{},name:"Turboblaze",rating:3,num:163,desc:"This Pokemon's moves and their effects ignore certain Abilities of other Pokemon. The Abilities that can be negated are Armor Tail, Aroma Veil, Aura Break, Battle Armor, Big Pecks, Bulletproof, Clear Body, Contrary, Damp, Dazzling, Disguise, Dry Skin, Earth Eater, Filter, Flash Fire, Flower Gift, Flower Veil, Fluffy, Friend Guard, Fur Coat, Good as Gold, Grass Pelt, Guard Dog, Heatproof, Heavy Metal, Hyper Cutter, Ice Face, Ice Scales, Illuminate, Immunity, Inner Focus, Insomnia, Keen Eye, Leaf Guard, Levitate, Light Metal, Lightning Rod, Limber, Magic Bounce, Magma Armor, Marvel Scale, Mind's Eye, Mirror Armor, Motor Drive, Multiscale, Oblivious, Overcoat, Own Tempo, Pastel Veil, Punk Rock, Purifying Salt, Queenly Majesty, Sand Veil, Sap Sipper, Shell Armor, Shield Dust, Simple, Snow Cloak, Solid Rock, Soundproof, Sticky Hold, Storm Drain, Sturdy, Suction Cups, Sweet Veil, Tangled Feet, Telepathy, Tera Shell, Thermal Exchange, Thick Fat, Unaware, Vital Spirit, Volt Absorb, Water Absorb, Water Bubble, Water Veil, Well-Baked Body, White Smoke, Wind Rider, Wonder Guard, and Wonder Skin. This affects every other Pokemon on the field, whether or not it is a target of this Pokemon's move, and whether or not their Ability is beneficial to this Pokemon.",shortDesc:"This Pokemon's moves and their effects ignore the Abilities of other Pokemon."},
twinkle:{onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Fairy" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Twinkle boost");
                return this.chainModify(1.5);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === "Fairy" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Twinkle boost");
                return this.chainModify(1.5);
            }
        },flags:{},name:"Twinkle",rating:2,num:-43,shortDesc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Fairy attacks.",desc:"At 1/3 or less of its max HP, this Pokemon's offensive stat is 1.5x with Fairy attacks."},
unaware:{flags:{breakable:1},name:"Unaware",rating:4,num:109,desc:"This Pokemon ignores other Pokemon's Attack, Special Attack, and accuracy stat stages when taking damage, and ignores other Pokemon's Defense, Special Defense, and evasiveness stat stages when dealing damage.",shortDesc:"This Pokemon ignores other Pokemon's stat stages when taking or doing damage."},
unburden:{condition:{},flags:{},name:"Unburden",rating:3.5,num:84,desc:"If this Pokemon loses its held item for any reason, its Speed is doubled as long as it remains active, has this Ability, and is not holding an item.",shortDesc:"Speed is doubled on held item loss; boost is lost if it switches, gets new item/Ability."},
unnerve:{onSwitchInPriority:1,flags:{},name:"Unnerve",rating:1,num:127,desc:"While this Pokemon is active, it prevents opposing Pokemon from using their Berries. This Ability activates before hazards and other Abilities take effect.",shortDesc:"While this Pokemon is active, it prevents opposing Pokemon from using their Berries."},
unseenfist:{flags:{},name:"Unseen Fist",rating:2,num:260,shortDesc:"This Pokemon's contact moves ignore the target's protection, except Max Guard.",desc:"This Pokemon's contact moves ignore the target's protection, except Max Guard."},
unrelentingstampede:{onStart(pokemon) {
            const fallen = Math.min(pokemon.side.foe.pokemon.filter((p) => p.fainted).length, 5);
            if (fallen > 0) {
                this.add("-start", pokemon, `fallen${fallen}`, "[silent]");
                this.effectState.fallen = fallen;
            }
        },onEnd(pokemon) {
            if (this.effectState.fallen) {
                this.add("-end", pokemon, `fallen${this.effectState.fallen}`, "[silent]");
            }
        },onResidual(pokemon) {
            const fallen = Math.min(pokemon.side.foe.pokemon.filter((p) => p.fainted).length, 5);
            if (fallen > 0) {
                this.add("-end", pokemon, `fallen${this.effectState.fallen}`, "[silent]");
                this.add("-start", pokemon, `fallen${fallen}`, "[silent]");
                this.add("-activate", pokemon, "ability: Unrelenting Stampede");
                this.effectState.fallen = fallen;
            }
        },onBasePowerPriority:21,onBasePower(basePower, attacker, defender, move) {
            if (this.effectState.fallen) {
                const powMod = [4096, 4506, 4915, 5325, 5734, 6144];
                this.debug(`Supreme Overlord boost: ${powMod[this.effectState.fallen]}/4096`);
                return this.chainModify([powMod[this.effectState.fallen], 4096]);
            }
        },flags:{},name:"Unrelenting Stampede",rating:4,num:-37,desc:"This Pokemon's moves have their power multiplied by 1+(X*0.1), where X is the total number of times any Pokemon has fainted on the user's side when this Ability became active, and X cannot be greater than 5.",shortDesc:"This Pokemon's moves have 10% more power for each fainted opposing Pokemon, up to 5."},
usurped:{onStart(pokemon) {
            if (pokemon.hp >= pokemon.maxhp) {
                for (const target of pokemon.adjacentFoes()) {
                    if (!target.volatiles["taunt"]) {
                        target.addVolatile("taunt", pokemon);
                        this.add("-activate", pokemon, "ability: Usurped", "[from] ability: Usurped", "[of] " + pokemon);
                    }
                }
            }
        },onUpdate(pokemon) {
            if (pokemon.status === "psn" || pokemon.status === 'tox') {
                this.add("-activate", pokemon, "ability: Usurped");
                pokemon.cureStatus();
            }
        },onSetStatus(status, target, source, effect) {
            if (status.id !== "psn" || status.id !== "tox")
                return;
            if (effect?.status) {
                this.add("-immune", target, "[from] ability: Usurped");
            }
            return false;
        },flags:{},name:"Usurped",rating:2.5,num:-32,shortDesc:"Immune to Poison. Taunts for 3 turns on switch-in if at full HP.",desc:"Immune to Poison. Taunts for 3 turns on switch-in if at full HP."},
usurper:{onDamagingHit(damage, target, source, move) {
            if (this.checkMoveMakesContact(move, source, target)) {
                source.addVolatile("confusion", target);
            }
        },flags:{},name:"Usurper",rating:2,num:-33,shortDesc:"Confuses Pokemon that make contact with this Pokemon.",desc:"Confuses Pokemon that make contact with this Pokemon."},
valorheart:{onBasePowerPriority:21,onBasePower(basePower, source, target, move) {
            if ((source === this.effectState.target &&
                typeof basePower === "number") ||
                (source.isAlly(this.effectState.target) &&
                    typeof basePower === "number")) {
                return this.chainModify([4915, 4096]);
            }
        },flags:{},name:"Valor Heart",rating:3,num:-51,shortDesc:"Base Power of moves used by this Pokemon or its allies is multiplied by 1.2.",desc:"Base Power of moves used by this Pokemon or its allies is multiplied by 1.2."},
vesselofruin:{flags:{},name:"Vessel of Ruin",rating:4.5,num:284,shortDesc:"Active Pokemon without this Ability have their Special Attack multiplied by 0.75.",desc:"Active Pokemon without this Ability have their Special Attack multiplied by 0.75."},
victorystar:{onAnyModifyAccuracyPriority:-1,flags:{},name:"Victory Star",rating:2,num:162,shortDesc:"This Pokemon and its allies' moves have their accuracy multiplied by 1.1.",desc:"This Pokemon and its allies' moves have their accuracy multiplied by 1.1."},
vitalspirit:{flags:{breakable:1},name:"Vital Spirit",rating:1.5,num:72,shortDesc:"This Pokemon cannot fall asleep. Gaining this Ability while asleep cures it.",desc:"This Pokemon cannot fall asleep. Gaining this Ability while asleep cures it."},
voltabsorb:{flags:{breakable:1},name:"Volt Absorb",rating:3.5,num:10,desc:"This Pokemon is immune to Electric-type moves and restores 1/4 of its maximum HP, rounded down, when hit by an Electric-type move.",shortDesc:"This Pokemon heals 1/4 of its max HP when hit by Electric moves; Electric immunity."},
vorpal:{onModifySpePriority:5,onModifySpe(spe, pokemon) {
            if (pokemon.status) {
                return this.chainModify(1.5);
            }
        },flags:{},name:"Vorpal",rating:3,num:-38,shortDesc:"If this Pokemon is statused, its Speed is 1.5x; ignores burn halving physical damage.",desc:"If this Pokemon is statused, its Speed is 1.5x; ignores burn halving physical damage."},
wanderingspirit:{flags:{},name:"Wandering Spirit",rating:2.5,num:254,desc:"Pokemon making contact with this Pokemon have their Ability swapped with this one. Does not affect Pokemon with the Abilities As One, Battle Bond, Comatose, Commander, Disguise, Embody Aspect, Hunger Switch, Ice Face, Illusion, Multitype, Neutralizing Gas, Poison Puppeteer, Power Construct, Protosynthesis, Quark Drive, RKS System, Schooling, Shields Down, Stance Change, Tera Shell, Tera Shift, Teraform Zero, Wonder Guard, Zen Mode, or Zero to Hero.",shortDesc:"Pokemon making contact with this Pokemon have their Ability swapped with this one."},
waterabsorb:{flags:{breakable:1},name:"Water Absorb",rating:3.5,num:11,desc:"This Pokemon is immune to Water-type moves and restores 1/4 of its maximum HP, rounded down, when hit by a Water-type move.",shortDesc:"This Pokemon heals 1/4 of its max HP when hit by Water moves; Water immunity."},
waterbubble:{onSourceModifyAtkPriority:5,onSourceModifySpAPriority:5,flags:{breakable:1},name:"Water Bubble",rating:4.5,num:199,desc:"This Pokemon's offensive stat is doubled while using a Water-type attack. If a Pokemon uses a Fire-type attack against this Pokemon, that Pokemon's offensive stat is halved when calculating the damage to this Pokemon. This Pokemon cannot be burned. Gaining this Ability while burned cures it.",shortDesc:"This Pokemon's Water power is 2x; it can't be burned; Fire power against it is halved."},
watercompaction:{flags:{},name:"Water Compaction",rating:1.5,num:195,shortDesc:"This Pokemon's Defense is raised 2 stages after it is damaged by a Water-type move.",desc:"This Pokemon's Defense is raised 2 stages after it is damaged by a Water-type move."},
waterveil:{flags:{breakable:1},name:"Water Veil",rating:2,num:41,shortDesc:"This Pokemon cannot be burned. Gaining this Ability while burned cures it.",desc:"This Pokemon cannot be burned. Gaining this Ability while burned cures it."},
weakarmor:{flags:{},name:"Weak Armor",rating:1,num:133,desc:"If a physical attack hits this Pokemon, its Defense is lowered by 1 stage and its Speed is raised by 2 stages.",shortDesc:"If a physical attack hits this Pokemon, Defense is lowered by 1, Speed is raised by 2."},
welkintorch:{onDamage(damage, target, source, effect) {
            if (effect.effectType !== "Move") {
                if (effect.effectType === "Ability")
                    this.add("-activate", source, "ability: " + effect.name);
                return false;
            }
        },flags:{},name:"Welkin Torch",rating:3,num:-14,shortDesc:"This pokemon is immune to indirect damage.",desc:"This pokemon is immune to indirect damage."},
wellbakedbody:{flags:{breakable:1},name:"Well-Baked Body",rating:3.5,num:273,desc:"This Pokemon is immune to Fire-type moves and raises its Defense by 2 stages when hit by a Fire-type move.",shortDesc:"This Pokemon's Defense is raised 2 stages if hit by a Fire move; Fire immunity."},
whitesmoke:{flags:{breakable:1},name:"White Smoke",rating:2,num:73,shortDesc:"Prevents other Pokemon from lowering this Pokemon's stat stages.",desc:"Prevents other Pokemon from lowering this Pokemon's stat stages."},
wimpout:{flags:{},name:"Wimp Out",rating:1,num:193,desc:"When this Pokemon has more than 1/2 its maximum HP and takes damage bringing it to 1/2 or less of its maximum HP, it immediately switches out to a chosen ally. This effect applies after all hits from a multi-hit move. This effect is prevented if the move had a secondary effect removed by the Sheer Force Ability. This effect applies to both direct and indirect damage, except Curse and Substitute on use, Belly Drum, Pain Split, and confusion damage.",shortDesc:"This Pokemon switches out when it reaches 1/2 or less of its maximum HP."},
windpower:{onDamagingHitOrder:1,flags:{},name:"Wind Power",rating:1,num:277,desc:"This Pokemon gains the Charge effect when it takes a hit from a wind move or when Tailwind begins on this Pokemon's side.",shortDesc:"This Pokemon gains the Charge effect when hit by a wind move or Tailwind begins."},
windrider:{flags:{breakable:1},name:"Wind Rider",rating:3.5,num:274,desc:"This Pokemon is immune to wind moves and raises its Attack by 1 stage when hit by a wind move or when Tailwind begins on this Pokemon's side.",shortDesc:"Attack raised by 1 if hit by a wind move or Tailwind begins. Wind move immunity."},
winterarbiter:{onStart(pokemon) {
            if (this.field.isWeather("snowscape")) {
                this.boost({ atk: 1 }, pokemon);
                this.add("ability", pokemon, "[from] ability: Winter Arbiter");
            }
        },flags:{},name:"Winter Arbiter",rating:2,num:-65,shortDesc:"This Pokemon gains +1 Attack in Snow.",desc:"This Pokemon gains +1 Attack in Snow."},
wishreaper:{onSwitchOut(pokemon) {
            if (!pokemon.hp)
                return;
            let activated = false;
            for (const target of pokemon.adjacentFoes()) {
                if (!activated) {
                    this.add("-activate", pokemon, "ability: Wish Reaper");
                    activated = true;
                }
                if (target.volatiles["substitute"]) {
                    this.add("-immune", target);
                }
                else {
                    this.boost({ spa: -1 }, target, pokemon, null, true);
                }
            }
        },num:-72,name:"Wish Reaper",rating:3,flags:{},desc:"This Pokemon lower's opponent's Special Attack by 1 stage when it switches out."},
wonderguard:{flags:{failroleplay:1,noreceiver:1,noentrain:1,failskillswap:1,breakable:1},name:"Wonder Guard",rating:5,num:25,shortDesc:"This Pokemon can only be damaged by supereffective moves and indirect damage.",desc:"This Pokemon can only be damaged by supereffective moves and indirect damage."},
wonderskin:{onModifyAccuracyPriority:10,flags:{breakable:1},name:"Wonder Skin",rating:2,num:147,desc:"Non-damaging moves that check accuracy have their accuracy changed to 50% when used against this Pokemon. This effect comes before other effects that modify accuracy.",shortDesc:"Status moves with accuracy checks are 50% accurate when used on this Pokemon."},
zenmode:{onResidualOrder:29,condition:{},flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"Zen Mode",rating:0,num:161,desc:"If this Pokemon is a Darmanitan or Galarian Darmanitan, it changes to Zen Mode if it has 1/2 or less of its maximum HP at the end of a turn. If Darmanitan's HP is above 1/2 of its maximum HP at the end of a turn, it changes back to Standard Mode.",shortDesc:"If Darmanitan, at end of turn changes Mode to Standard if > 1/2 max HP, else Zen."},
zerotohero:{flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1,notransform:1},name:"Zero to Hero",rating:5,num:278,shortDesc:"If this Pokemon is a Palafin in Zero Form, switching out has it change to Hero Form.",desc:"If this Pokemon is a Palafin in Zero Form, switching out has it change to Hero Form."},
tidesigil:{onStart(pokemon) {
            if (!pokemon.tideSigilUsed && !pokemon.tideSigilOneTime) {
                let activated = false;
                for (const target of pokemon.adjacentFoes()) {
                    if (!target.volatiles["substitute"]) {
                        this.add("-activate", pokemon, "ability: Tide Sigil", "[from] ability: Tide Sigil", "[of] " + pokemon);
                        target.addVolatile("encore", pokemon);
                        if (!activated && target.volatiles['encore']) {
                            this.boost({ spe: 1 });
                            pokemon.tideSigilUsed = true;
                            activated = true;
                        }
                        pokemon.tideSigilOnetime = true;
                    }
                }
            }
        },onModifyMove(move, pokemon, target) {
            if (move.id === "encore" && !target?.volatiles["encore"] && target?.lastMove) {
                this.boost({ spe: 1 });
            }
        },flags:{},name:"Tide Sigil",rating:4,num:-103,shortDesc:"Once per battle: Encores the opponent on switch in and raises Speed by 1.",desc:"Once per battle: Encores the opponent on switch in and raises Speed by 1."},
grimsigil:{onStart(pokemon) {
            if (!pokemon.grimSigilUsed && !pokemon.grimSigilOneTime) {
                let activated = false;
                for (const target of pokemon.adjacentFoes()) {
                    if (!target.volatiles["substitute"]) {
                        this.add("-activate", pokemon, "ability: Grim Sigil", "[from] ability: Grim Sigil", "[of] " + pokemon);
                        target.addVolatile("disable", pokemon);
                        if (!activated && target.volatiles['disable']) {
                            this.boost({ atk: 1 });
                            pokemon.grimSigilUsed = true;
                            activated = true;
                        }
                        pokemon.grimSigilOneTime = true;
                    }
                }
            }
        },onModifyMove(move, pokemon, target) {
            if (move.id === "disable" && !target?.volatiles["disable"] && target?.lastMove) {
                this.boost({ atk: 1 });
            }
        },flags:{},name:"Grim Sigil",rating:4,num:-80,shortDesc:"Once per battle: Disables the opponent's last move on switch in and raises Atk by 1.",desc:"Once per battle: Disables the opponent's last move on switch in and raises Atk by 1."},
fierytouch:{onSourceDamagingHit(damage, target, source, move) {
            if (this.checkMoveMakesContact(move, target, source)) {
                if (this.randomChance(3, 10)) {
                    target.trySetStatus("brn", source);
                }
            }
        },flags:{},name:"Fiery Touch",rating:3,num:-81,desc:"Every time this Pokemon's move makes contact with an opponent, there is a 30% chance that the target will be burned.",shortDesc:"30% chance that this Pokemon's contact moves will burn the target."},
burnberserker:{onAnyAfterSetStatus(status, target, source, effect) {
            if (source !== this.effectState.target ||
                target === source ||
                effect.effectType !== "Move")
                return;
            if (status.id === "brn") {
                source.addVolatile("focusenergy");
                this.add("-activate", source, "ability: Burn Berserker");
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Burn Berserker",rating:3,num:-82,shortDesc:"This Pokemon gets Focus Energy after burning an oppoenent.",desc:"This Pokemon gets Focus Energy after burning an oppoenent."},
paralysisphantom:{onAnyAfterSetStatus(status, target, source, effect) {
            if (source !== this.effectState.target ||
                target === source ||
                effect.effectType !== "Move")
                return;
            if (status.id === "par") {
                const item = target.takeItem(source);
                if (item) {
                    this.add("-activate", source, "ability: Paralysis Phantom");
                    this.add("-enditem", target, item.name, "[from] ability: Paralysis Phantom", `[of] ${source}`);
                }
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Paralysis Phantom",rating:3,num:-83,shortDesc:"Knocks off the held item of a Pokemon paralyzed by this Pokemon's moves.",desc:"Knocks off the held item of a Pokemon paralyzed by this Pokemon's moves."},
freezefanatic:{onResidualOrder:6,onResidualSubOrder:2,onResidual(target, source, effect) {
            for (const opponent of target.adjacentFoes()) {
                if (opponent.status === "frz") {
                    opponent.cureStatus();
                    target.addVolatile("focusenergy");
                    this.add("-activate", target, "ability: Freeze Fanatic");
                }
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Freeze Fanatic",rating:3,num:-84,shortDesc:"Thaws out frozen oppoents and gets Focus Energy buff when it does so.",desc:"Thaws out frozen oppoents and gets Focus Energy buff when it does so."},
sleepsentinel:{onDamagingHitOrder:1,onDamagingHit(damage, target, source, move) {
            if (target.status === 'slp' && this.checkMoveMakesContact(move, source, target, true)) {
                this.damage(source.baseMaxhp / 8, source, target);
            }
        },flags:{},name:"Sleep Sentinel",rating:3,num:-85,shortDesc:"When this Pokemon is asleep, making contact with it deals damage to the attacker.",desc:"When this Pokemon is asleep, making contact with it deals damage to the attacker."},
confusionconjurer:{onModifyCritRatio(critRatio, source, target) {
            if ((target && target.volatiles['confusion']))
                return 5;
        },flags:{},name:"Confusion Conjurer",rating:3,num:-86,shortDesc:"This Pokemon's moves will always crit against confused targets.",desc:"This Pokemon's moves will always crit against confused targets."},
malicemender:{onBeforeMove(source, target, move) {
            source.abilityState.maliceUsed = false;
            let possibleTargets = source.side.pokemon;
            let ally;
            for (ally of possibleTargets) {
                if (["slp", "frz", "par", "psn", "tox", "brn"].includes(ally.status) &&
                    source.abilityState.maliceUsed === false &&
                    (move.name === "Heal Bell" || move.name === "Aromatherapy")) {
                    source.abilityState.maliceUsed = true;
                }
            }
            if (["slp", "frz", "par", "psn", "tox", "brn"].includes(source.status) &&
                move.name === "Remedial Chain" &&
                source.abilityState.maliceUsed === false) {
                source.abilityState.maliceUsed = true;
            }
            if (["slp", "frz", "par", "psn", "tox", "brn"].includes(target.status) &&
                move.name === "Remedial Chain" &&
                source.abilityState.maliceUsed === false) {
                source.abilityState.maliceUsed = true;
            }
        },onAfterMove(source, move) {
            if (source.abilityState.maliceUsed === true) {
                this.boost({ spa: 1 }, source);
                source.abilityState.maliceUsed = false;
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Malice Mender",rating:3,num:-87,shortDesc:"This Pokemon gets +1 Sp. Atk when it cures a status condition.",desc:"This Pokemon gets +1 Sp. Atk when it cures a status condition."},
infernalwebs:{onTryMove(pokemon, source, move) {
            this.effectState.caught = false;
            let foes = pokemon.adjacentFoes();
            let foe;
            if (move.id === "stickyweb") {
                for (foe of foes)
                    if (foe.isGrounded() && !foe.hasItem("heavydutyboots") && !foe.hasType("Ghost") && !foe.side.getSideCondition("Sticky Web")) {
                        foe.addVolatile("trapped", pokemon, move, "trapper");
                        this.effectState.caught = true;
                    }
            }
        },onFoeTrapPokemon(pokemon) {
            let foes = pokemon.adjacentFoes();
            let foe;
            for (foe of foes) {
                if (pokemon.isGrounded() &&
                    !pokemon.hasItem("heavydutyboots") &&
                    !pokemon.hasAbility("Breach") &&
                    pokemon.side.getSideCondition("Sticky Web") &&
                    !pokemon.activeTurns &&
                    !pokemon.types.includes("Ghost") &&
                    !this.effectState.caught) {
                    pokemon.tryTrap();
                    if (pokemon.tryTrap()) {
                        pokemon.maybeTrapped = true;
                        this.hint(pokemon.name + " can no longer escape!");
                    }
                    pokemon.trySetStatus("brn", foe);
                }
            }
        },name:"Infernal Webs",rating:2,num:-88,shortDesc:"Traps and burns opponents that switch in webs.",desc:"Traps and burns opponents that switch in webs."},
redress:{onDamagingHit(damage, target, source, move) {
            if (move.type === "Dark") {
                this.boost({ spe: 1 });
            }
        },name:"Redress",rating:2.5,num:-89,shortDesc:"This Pokemon's Speed is boosted by 1 stage after being hit by a dark type attack.",desc:"This Pokemon's Speed is boosted by 1 stage after being hit by a dark type attack."},
miasmaleak:{onDamagingHit(damage, target, source, move) {
            this.field.setTerrain("corrosiveterrain");
        },flags:{},name:"Miasma Leak",rating:1,num:245,shortDesc:"When this Pokemon is hit by an attack, the effect of Corrosive Terrain begins.",desc:"When this Pokemon is hit by an attack, the effect of Corrosive Terrain begins."},
hollowheart:{onAnyFaintPriority:1,onAnyFaint() {
            this.boost({ spa: 1 }, this.effectState.target);
        },flags:{},name:"Hollow-Heart",rating:3.5,num:-90,shortDesc:"This Pokemon's Special Attack is raised by 1 stage when another Pokemon faints.",desc:"This Pokemon's Special Attack is raised by 1 stage when another Pokemon faints."},
umbralsurge:{onStart(pokemon) {
            const terrain = this.field.getTerrain();
            this.add("-ability", pokemon, "Umbral Surge");
            if (!pokemon.surged) {
                switch (terrain.name) {
                    case 'Electric Terrain':
                        this.boost({ spe: 1 });
                        break;
                    case 'Psychic Terrain':
                        this.boost({ spa: 1 });
                        break;
                    case 'Misty Terrain':
                        this.boost({ spd: 1 });
                        break;
                    case 'Grassy Terrain':
                        this.boost({ def: 1 });
                        break;
                    case 'Corrosive Terrain':
                        this.boost({ atk: 1 });
                        break;
                }
            }
            this.field.clearTerrain();
            pokemon.surged = true;
        },flags:{},name:"Umbral Surge",rating:2,num:-98,desc:"On switch-in, this Pokemon clears the active terrain, and gains a boost depending on which terrain was cleared. Electric Terrain gives Speed, Psychic Terrain gives Special Attack, Misty Terrain gives Special Defense, Grassy Terrain gives Defense, and Corrosive Terrain gives Attack. This effect only activates once per battle.",shortDesc:"This Pokemon clears terrain when it switches in, and boosts depending on the terrain."},
icebound:{onStart(pokemon) {
            if (this.field.isWeather('snowscape') || this.field.isWeather('hail')) {
                this.add("-ability", pokemon, "Icebound");
            }
        },onDamage(damage, target, source, effect) {
            if (this.field.isWeather('snowscape') || this.field.isWeather('hail')) {
                if (effect && effect.id === 'stealthrock' || effect.id === 'gmaxsteelsurge' || effect.id === 'spikes') {
                    return false;
                }
            }
        },flags:{},name:"Icebound",rating:3,num:-92,shortDesc:"If Snow is active, this Pokemon is immune to the effects of hazards.",desc:"If Snow is active, this Pokemon is immune to the effects of hazards."},
reap:{onModifyMovePriority:19,onModifyMove(move) {
            if (move.flags["slicing"]) {
                this.debug("Reap boost");
                move.willCrit = true;
            }
        },flags:{},name:"Reap",rating:3.5,num:-93,shortDesc:"This Pokemon's slicing always land critical hits.",desc:"This Pokemon's slicing always land critical hits."},
necromancy:{onBeforeMove(source, target, move) {
            if (move.category === "Physical") {
                move.overrideOffensiveStat = 'spa';
            }
        },flags:{},name:"Necromancy",rating:4,num:-94,desc:"Physical moves used by this Pokemon use the Pokemon's Special Attack instead of it's Attack when calculating damage.",shortDesc:"Physical moves use Sp. Atk."},
fervorswitch:{onSwitchIn(pokemon) {
            if ((this.field.isWeather('sunnyday') || this.field.isWeather('desolateland')) && pokemon.species.name === "Meloetta-Delta") {
                this.add("-ability", pokemon, "Fervor Switch");
                pokemon.formeChange("Meloetta-Delta-Allegro");
            }
            if (!(this.field.isWeather('sunnyday') || this.field.isWeather('desolateland')) && pokemon.species.name === "Meloetta-Delta-Allegro") {
                this.add("-ability", pokemon, "Fervor Switch");
                pokemon.formeChange("Meloetta-Delta");
            }
        },onWeatherChange(pokemon) {
            if ((this.field.isWeather('sunnyday') || this.field.isWeather('desolateland')) && pokemon.species.name === "Meloetta-Delta") {
                this.add("-ability", pokemon, "Fervor Switch");
                pokemon.formeChange("Meloetta-Delta-Allegro");
            }
            if (!(this.field.isWeather('sunnyday') || this.field.isWeather('desolateland')) && pokemon.species.name === "Meloetta-Delta-Allegro") {
                this.add("-ability", pokemon, "Fervor Switch");
                pokemon.formeChange("Meloetta-Delta");
            }
        },onModifyMove(move) {
            if (move.flags["sound"] && move.category !== "Status") {
                this.debug("Adding Fervor Confusion");
                if (!move.secondaries)
                    move.secondaries = [];
                for (const secondary of move.secondaries) {
                    if (secondary.volatileStatus === "confusion")
                        return;
                }
                move.secondaries.push({
                    chance: 10,
                    volatileStatus: "confusion",
                });
            }
        },flags:{},name:"Fervor Switch",rating:4,num:-95,shortDesc:"Changes Meloetta-Delta's form depending if sun is up.",desc:"Changes Meloetta-Delta's form depending if sun is up."},
conviction:{onModifyDamage(damage, source, target, move) {
            if (move && target.getMoveHitData(move).typeMod > 0) {
                return this.chainModify([5120, 4096]);
            }
        },flags:{},name:"Conviction",rating:2.5,num:-100,shortDesc:"This Pokemon's attacks that are super effective against the target do 1.25x damage.",desc:"This Pokemon's attacks that are super effective against the target do 1.25x damage."},
torquestep:{onBasePowerPriority:21,onBasePower(basePower, attacker, defender, move) {
            if (move.flags["kick"]) {
                return this.chainModify([5325, 4096]);
            }
        },flags:{},name:"Torque Step",rating:3,num:-97,shortDesc:"This Pokemon's Kicking moves have their power multiplied by 1.3.",desc:"This Pokemon's Kicking moves have their power multiplied by 1.3."},
cosmoshift:{onSwitchInPriority:2,onSwitchIn(pokemon) {
            if (pokemon.baseSpecies.baseSpecies !== "Terapagos")
                return;
            if (pokemon.species.forme !== "Cosmic") {
                this.add("-activate", pokemon, "ability: Cosmo Shift");
                pokemon.formeChange("Terapagos-ATOM-Cosmic", this.effect, true);
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1,notransform:1},name:"Cosmo Shift",rating:3,num:-103,shortDesc:"If this Pokemon is Terapagos-ATOM, it transforms into its Galactic form on entry.",desc:"If this Pokemon is Terapagos-ATOM, it transforms into its Galactic form on entry."},
accretionshell:{onFoeModifySTAB(stab, source, target, move) {
            if (stab > 1) {
                return 1;
            }
        },flags:{breakable:1},name:"Accretion Shell",rating:3,num:-104,shortDesc:"STAB moves used against this Pokemon lose their STAB bonus.",desc:"STAB moves used against this Pokemon lose their STAB bonus."},
zodiacorbit:{onStart(pokemon) {
            if (pokemon.baseSpecies.name !== "Terapagos-ATOM-Galactic" && !pokemon.zodiac)
                return;
            if (this.field.weather || this.field.terrain) {
                this.add("-ability", pokemon, "Zodiac Orbit");
                this.field.clearWeather();
                this.field.clearTerrain();
                pokemon.zodiac = true;
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1},name:"Zodiac Orbit",rating:2.5,num:-105,shortDesc:"Terapagos-ATOM-Cosmic: Clears weather and terrain. Once per battle.",desc:"Terapagos-ATOM-Cosmic: Clears weather and terrain. Once per battle."},
spinurgy:{onBasePower(relayVar, source, target, move) {
            if (source.abilityState.spinurgy === 1 && move.flags["spin"]) {
                return this.chainModify([5325, 4096]);
            }
            if (source.abilityState.spinurgy > 1 && move.flags["spin"]) {
                return this.chainModify([6144, 4096]);
            }
        },onModifyMove(move, pokemon, target) {
            if (pokemon.abilityState.spinurgy > 2 && !move.flags["spin"]) {
                move.flags["spin"] = 1;
            }
        },onResidual(target, source, effect) {
            target.abilityState.spinurgy = (target.abilityState.spinurgy || 0) + 1;
            let spin = target.abilityState.spinurgy;
            if (spin === 1) {
                this.hint(`${target.name} started spinning!`);
            }
            else if (spin === 2) {
                this.hint(`${target.name} is spinning even faster!`);
            }
            else if (spin > 2) {
                this.hint(`${target.name} is spinning at max velocity!`);
            }
        },onSwitchOut(pokemon) {
            pokemon.abilityState.spinury = 0;
        },flags:{},name:"Spinurgy",rating:2.5,num:-106,shortDesc:"Spinning moves get stronger with time, after 3 turns all moves are spinning.",desc:"Spinning moves get stronger with time, after 3 turns all moves are spinning."},
acclimate:{onAfterMove(source, target, move) {
            if (source.baseSpecies.name === "Mew-ATOM" && (move.category === "Physical" || move.category === "Special")) {
                this.heal(source.baseMaxhp / 16, source, source);
            }
            else if (move.category === "Physical" || move.category === "Special") {
                this.damage(source.baseMaxhp / 16, source, source);
            }
        },flags:{},name:"Acclimate",rating:3,num:-107,shortDesc:"Mew-ATOM: Heal 1/16th max HP after attack. Otherwise take 1/16th max HP damage. ",desc:"Mew-ATOM: Heal 1/16th max HP after attack. Otherwise take 1/16th max HP damage. "},
shadowwick:{onChargeMove(source, target, move) {
            if (move.flags["charge"] && source.activeTurns === 1) {
                this.add("-activate", source, "ability: Shadow Wick");
                this.attrLastMove("[still]");
                this.addMove("-anim", source, move.name, target);
                return false;
            }
        },flags:{},name:"Shadow Wick",rating:2,num:-108,shortDesc:"This Pokemon's charge moves don't require charge on first turn on field.",desc:"This Pokemon's charge moves don't require charge on first turn on field."},
spoiledgoods:{onModifyTypePriority:-1,onModifyType(move, pokemon) {
            const noModifyType = [
                "judgment",
                "multiattack",
                "naturalgift",
                "revelationdance",
                "technoblast",
                "terrainpulse",
                "weatherball",
            ];
            if (move.type === "Grass" &&
                (!noModifyType.includes(move.id) || this.activeMove?.isMax) &&
                !(move.isZ && move.category !== "Status") &&
                !(move.name === "Tera Blast" && pokemon.terastallized)) {
                move.type = "Poison";
                move.typeChangerBoosted = this.effect;
            }
        },onBasePowerPriority:23,onBasePower(basePower, pokemon, target, move) {
            if (move.typeChangerBoosted === this.effect)
                return this.chainModify([4915, 4096]);
        },flags:{},name:"Spoiled Goods",rating:3.5,num:-109,shortDesc:"This Pokemon's Grass-type moves become Poison type and have 1.2x power.",desc:"This Pokemon's Grass-type moves become Poison type and have 1.2x power."},
asonelochtrier:{onSwitchInPriority:1,onStart(pokemon) {
            if (this.effectState.unnerved)
                return;
            this.add("-ability", pokemon, "As One");
            this.add("-ability", pokemon, "Unnerve");
            this.effectState.unnerved = true;
        },onEnd() {
            this.effectState.unnerved = false;
        },onFoeTryEatItem() {
            return !this.effectState.unnerved;
        },onSourceAfterFaint(length, target, source, effect) {
            if (effect && effect.effectType === "Move") {
                this.boost({ spd: length }, source, source, this.dex.abilities.get("abyssalneigh"));
            }
        },flags:{failroleplay:1,noreceiver:1,noentrain:1,notrace:1,failskillswap:1,cantsuppress:1},name:"As One (Lochtrier)",rating:3.5,num:-110,shortDesc:"Combination of the Unnerve and Abyssal Neigh Abilities.",desc:"Combination of the Unnerve and Abyssal Neigh Abilities."},
weeding:{onAfterMoveSecondarySelf(source, target, move) {
            if (move.category === "Physical" || move.category === "Special") {
                if (move.type === "Grass") {
                    this.add("-activate", source, "ability: Weeding");
                    const sideConditions = [
                        "spikes",
                        "toxicspikes",
                        "stealthrock",
                        "stickyweb",
                        "gmaxsteelsurge",
                    ];
                    for (const condition of sideConditions) {
                        if (source.hp && source.side.removeSideCondition(condition)) {
                            this.add("-sideend", source.side, this.dex.conditions.get(condition).name, "[from] ability: Weeding", `[of] ${source}`);
                        }
                    }
                }
            }
        },flags:{},name:"Weeding",rating:3,num:-111,shortDesc:"Offensive grass moves clear user's hazards",desc:"Offensive grass moves clear user's hazards"},
hypervirulent:{onDamagingHit(damage, target, source, move) {
            if (this.checkMoveMakesContact(move, source, target) && !(source.types.includes("Poison") || source.types.includes("Steel"))) {
                if (this.randomChance(3, 10)) {
                    source.addVolatile("viremic", target);
                }
            }
        },flags:{},name:"Hypervirulent",rating:2,num:-112,desc:"When damaged by a move that makes contact, this Pokemon has a 30% chance to inflict the Viremic conditon on the attacker. Viremic deals damage equal to 1/8th of the target's maximum HP per turn.",shortDesc:"30% chance to inflict Viremic on opponent on contact."},
unchained:{onStart(pokemon) {
            if (!pokemon.item) {
                this.boost({ spe: 1 }, pokemon);
            }
        },flags:{},name:"Unchained",rating:3,num:-113,shortDesc:"On switch-in, this Pokemon's Speed is raised by one stage if they don't have a held item.",desc:"On switch-in, this Pokemon's Speed is raised by one stage if they don't have a held item."},
fulltilt:{onStart(pokemon) {
            pokemon.abilityState.choiceLock = "";
        },onBeforeMove(pokemon, target, move) {
            if (move.isZOrMaxPowered || move.id === "struggle")
                return;
            if (pokemon.abilityState.choiceLock &&
                pokemon.abilityState.choiceLock !== move.id) {
                this.addMove("move", pokemon, move.name);
                this.attrLastMove("[still]");
                this.debug("Disabled by Full Tilt");
                this.add("-fail", pokemon);
                return false;
            }
        },onModifyMove(move, pokemon) {
            if (pokemon.abilityState.choiceLock ||
                move.isZOrMaxPowered ||
                move.id === "struggle")
                return;
            pokemon.abilityState.choiceLock = move.id;
        },onModifySpe(spe, pokemon) {
            this.debug("Full Tilt Spe Boost");
            return this.chainModify(1.5);
        },onDisableMove(pokemon) {
            if (!pokemon.abilityState.choiceLock)
                return;
            if (pokemon.volatiles["dynamax"])
                return;
            for (const moveSlot of pokemon.moveSlots) {
                if (moveSlot.id !== pokemon.abilityState.choiceLock) {
                    pokemon.disableMove(moveSlot.id, false, this.effectState.sourceEffect);
                }
            }
        },onEnd(pokemon) {
            pokemon.abilityState.choiceLock = "";
        },flags:{},name:"Full Tilt",rating:4.5,num:-114,desc:"This Pokemon's Speed is multiplied by 1.5, but it can only select the first move it executes. The move restriction does not apply while this Pokemon is Dynamaxed.",shortDesc:"This Pokemon's Speed is 1.5x, but it can only select the first move it executes."},
emperorwake:{onResidualOrder:5,onResidualSubOrder:3,onResidual(pokemon) {
            if (["raindance", "primordialsea"].includes(pokemon.effectiveWeather())) {
                this.debug("emperorwake");
                this.add("-activate", pokemon, "ability: Emperor Wake");
                this.boost({ atk: 1 }, pokemon);
            }
        },flags:{},name:"Emperor Wake",num:-115,rating:3.5,shortDesc:"In Rain: at the end of the turn +1 ATK.",desc:"In Rain: at the end of the turn +1 ATK."},
ampedvoice:{onModifyTypePriority:-1,onModifyType(move, pokemon) {
            const noModifyType = [
                "judgment",
                "multiattack",
                "naturalgift",
                "revelationdance",
                "technoblast",
                "terrainpulse",
                "weatherball",
            ];
            if (move.flags["sound"] &&
                (!noModifyType.includes(move.id) || this.activeMove?.isMax) &&
                !(move.isZ && move.category !== "Status") &&
                !(move.name === "Tera Blast" && pokemon.terastallized)) {
                move.type = "Electric";
                move.typeChangerBoosted = this.effect;
            }
        },flags:{},name:"Amped Voice",num:-116,rating:3,shortDesc:"This Pokemon's sound moves become Electric type.",desc:"This Pokemon's sound moves become Electric type."},
aromatic:{onAfterMove(source, target, move) {
            if (move.type === "Fairy" && move.category !== "Status") {
                this.field.setTerrain("mistyterrain");
            }
        },flags:{},name:"Aromatic",num:-117,rating:3,shortDesc:"Using an offensive Fairy-type move sets Misty Terrain on the field.",desc:"Using an offensive Fairy-type move sets Misty Terrain on the field."},
shadowpuppeteer:{onModifyMove(move, pokemon, target) {
            if (move.type === "Ghost" && move.category !== "Status") {
                this.debug("Adding Puppeteer Confusion");
                if (!move.secondaries)
                    move.secondaries = [];
                for (const secondary of move.secondaries) {
                    if (secondary.volatileStatus === "confusion")
                        return;
                }
                move.secondaries.push({
                    chance: 30,
                    volatileStatus: "confusion",
                });
            }
        },onFoeModifyMove(move, pokemon, target) {
            const foe = this.activeTarget?.name;
            if (pokemon.volatiles["confusion"] && target?.name === foe) {
                move.target = "self";
                this.hint(`${foe} made ${pokemon.name} use its move on itself!`);
            }
        },flags:{},name:"Shadow Puppeteer",num:-118,rating:3,shortDesc:"Ghost moves 30% to confuse. Confused targets hit themselves with status.",desc:"Ghost moves 30% to confuse. Confused targets hit themselves with status."},
wondermist:{onDamagingHit(damage, target, source, move) {
            if (this.checkMoveMakesContact(move, source, target)) {
                source.addVolatile('drowsy', target);
            }
        },flags:{},name:"Wonder Mist",num:-119,rating:2.5,shortDesc:"A Pokemon making contact with this Pokemon becomes drowsy.",desc:"A Pokemon making contact with this Pokemon becomes drowsy."},
autonomousblade:{onPrepareHit(source, target, move) {
            if (move.category === "Status" ||
                move.multihit ||
                move.flags["noparentalbond"] ||
                move.flags["charge"] ||
                move.flags["futuremove"] ||
                move.spreadHit ||
                move.isZ ||
                move.isMax ||
                !move.flags["slicing"])
                return;
            move.multihit = 2;
            move.multihitType = "parentalbond";
        },onSourceModifySecondaries(secondaries, target, source, move) {
            if (move.multihitType === "parentalbond" &&
                move.id === "secretpower" &&
                move.hit < 2) {
                return secondaries.filter((effect) => effect.volatileStatus === "flinch");
            }
        },flags:{},name:"Autonomous Blade",num:-120,rating:3,shortDesc:"This Pokemon's slicing moves hit twice. The second hit has its damage quartered.",desc:"This Pokemon's slicing moves hit twice. The second hit has its damage quartered."},
photonomy:{onTryHit(target, source, move) {
            if (target !== source && move.flags["beam"]) {
                this.add("-immune", target, "[from] ability: Photonomy");
                return null;
            }
        },onAllyTryHitSide(target, source, move) {
            if (move.flags["beam"]) {
                this.add("-immune", this.effectState.target, "[from] ability: Photonomy");
            }
        },flags:{breakable:1},name:"Photonomy",num:-121,rating:4,shortDesc:"This Pokemon is immune to Beam moves.",desc:"This Pokemon is immune to Beam moves."},
checkmate:{onStart(pokemon) {
            const fallen = Math.min(pokemon.side.foe.pokemon.filter((p) => p.fainted).length, 5);
            if (fallen > 0) {
                this.add("-start", pokemon, `fallen${fallen}`, "[silent]");
                this.effectState.fallen = fallen;
            }
        },onEnd(pokemon) {
            if (this.effectState.fallen) {
                this.add("-end", pokemon, `fallen${this.effectState.fallen}`, "[silent]");
            }
        },onResidual(pokemon) {
            const fallen = Math.min(pokemon.side.foe.pokemon.filter((p) => p.fainted).length, 5);
            if (fallen > 0) {
                this.add("-end", pokemon, `fallen${this.effectState.fallen}`, "[silent]");
                this.add("-start", pokemon, `fallen${fallen}`, "[silent]");
                this.add("-activate", pokemon, "ability: Checkmate");
                this.effectState.fallen = fallen;
            }
        },onBasePowerPriority:21,onBasePower(basePower, attacker, defender, move) {
            if (this.effectState.fallen) {
                const powMod = [4096, 4506, 4915, 5325, 5734, 6144];
                this.debug(`Checkmate boost: ${powMod[this.effectState.fallen]}/4096`);
                return this.chainModify([powMod[this.effectState.fallen], 4096]);
            }
        },flags:{},name:"Checkmate",rating:4,num:-122,desc:"This Pokemon's moves have their power multiplied by 1+(X*0.1), where X is the total number of times any Pokemon has fainted on the user's side when this Ability became active, and X cannot be greater than 5.",shortDesc:"This Pokemon's moves have 10% more power for each fainted opposing Pokemon, up to 5."},
beadsofcorruption:{onAfterMove(source, target, move) {
            if (move.category !== "Status" && move.type === "Poison") {
                this.effectState.poisonUsed = true;
            }
        },onResidual(pokemon) {
            if (!this.effectState.poisonUsed)
                return;
            this.effectState.poisonUsed = false;
            pokemon.side.foe.addSideCondition("toxicspikes", pokemon);
        },flags:{},name:"Beads of Corruption",rating:4,num:-123,shortDesc:"End of turn: sets 1 layer of Toxic Spikes on the foe's side if the user used a damaging Poison move.",desc:"End of turn: sets 1 layer of Toxic Spikes on the foe's side if the user used a damaging Poison move."},
swordofcorruption:{onResidual(pokemon, source, effect) {
            const possibleTargets = pokemon.adjacentFoes();
            if (!possibleTargets.length)
                return;
            const target = this.sample(possibleTargets);
            if (target && ["par"].includes(target.status)) {
                this.boost({ def: -1 }, target);
            }
        },flags:{},name:"Sword of Corruption",rating:4,num:-124,desc:"At the end of each turn, all paralyzed Pokemon on the opponent's side have their Defense lowered by 1.",shortDesc:"End of turn: Paralyzed foe's Defense is lowered by 1."},
eerieoverture:{onStart(pokemon) {
            let activated = false;
            for (const target of pokemon.adjacentFoes()) {
                if (!activated) {
                    this.add("-ability", pokemon, "Eerie Overture", "boost");
                    activated = true;
                }
                if (target.volatiles["substitute"]) {
                    this.add("-immune", target);
                }
                else {
                    this.boost({ spe: -1 }, target, pokemon, null, true);
                }
            }
        },flags:{},name:"Eerie Overture",rating:2.5,num:22,shortDesc:"On switch-in, lower the opponent's Speed by one stage.",desc:"On switch-in, lower the opponent's Speed by one stage."},
tabletsofcorruption:{onPrepareHit(source, target, move) {
            if (move.category === "Status" ||
                move.multihit ||
                move.flags["noparentalbond"] ||
                move.flags["charge"] ||
                move.flags["futuremove"] ||
                move.spreadHit ||
                move.isZ ||
                move.isMax)
                return;
            for (const target of this.getAllActive()) {
                if (target === source)
                    continue;
                if (this.queue.willMove(target)) {
                    return;
                }
            }
            move.multihit = 2;
            move.multihitType = "tabletsofcorruption";
        },flags:{},name:"Tablets of Corruption",rating:3,num:-39,desc:"If this Pokemon is last in the turn order, then its damaging move will hit two times, the second hit having 50% power.",shortDesc:"If this Pokemon goes last, its attack hits twice. Second hit has half power."},
vesselofcorruption:{onResidual(target, source, effect) {
            for (const foe of target.adjacentFoes()) {
                foe.clearBoosts();
                this.add("-clearboost", foe, "[from] ability: Vessel of Corruption", `[of] ${target}`);
            }
        },flags:{},name:"Vessel of Corruption",rating:4,num:-40,shortDesc:"At the end of each turn, resets all opponent's stat changes.",desc:"At the end of each turn, resets all opponent's stat changes."},
malice:{onModifyAtkPriority:5,onModifyAtk(atk, attacker, defender, move) {
            if (move.type === "Dark" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Malice boost");
                return this.chainModify(1.5);
            }
        },onModifySpAPriority:5,onModifySpA(atk, attacker, defender, move) {
            if (move.type === "Dark" && attacker.hp <= attacker.maxhp / 3) {
                this.debug("Malice boost");
                return this.chainModify(1.5);
            }
        },flags:{},name:"Malice",rating:2,num:-41,shortDesc:"If this Pokemon has 1/3rd or less HP, Dark-type moves have 1.5x power.",desc:"If this Pokemon has 1/3rd or less HP, Dark-type moves have 1.5x power."},
royalproxy:{onAfterUseItem(item, pokemon) {
            if (pokemon !== this.effectState.target)
                return;
            pokemon.addVolatile("substitute");
        },onTakeItem(item, pokemon) {
            pokemon.addVolatile("substitute");
        },onEnd(pokemon) {
            pokemon.removeVolatile("substitute");
        },flags:{},name:"Royal Proxy",rating:4,num:-42,shortDesc:"Substitute is created on held item loss.",desc:"Substitute is created on held item loss."},
mountaineer:{isNonstandard:"CAP",flags:{breakable:1},name:"Mountaineer",rating:3,num:-1,shortDesc:"On switch-in, this Pokemon avoids all Rock-type attacks and Stealth Rock.",desc:"On switch-in, this Pokemon avoids all Rock-type attacks and Stealth Rock."},
rebound:{isNonstandard:"CAP",onTryHitPriority:1,flags:{breakable:1},name:"Rebound",rating:3,num:-2,desc:"On switch-in, this Pokemon blocks certain status moves and instead uses the move against the original user.",shortDesc:"On switch-in, blocks certain status moves and bounces them back to the user."},
persistent:{isNonstandard:"CAP",flags:{},name:"Persistent",rating:3,num:-3,desc:"The duration of Gravity, Heal Block, Magic Room, Safeguard, Tailwind, Trick Room, and Wonder Room is increased by 2 turns if the effect is started by this Pokemon.",shortDesc:"When used, Gravity/Heal Block/Safeguard/Tailwind/Room effects last 2 more turns."},
intercept:{onBasePowerPriority:21,onBasePower(basePower, source, target, move) {
            if (move.category !== "Status" && !target.activeTurns) {
                this.debug("Intercept boost");
                return this.chainModify([5325, 4096]);
            }
        },flags:{},name:"Intercept",rating:3,num:-125,shortDesc:"This Pokemon's attacks deal 1.3x damage to Pokemon that switched in this turn.",desc:"This Pokemon's attacks deal 1.3x damage to Pokemon that switched in this turn."},
afterburner:{onBasePowerPriority:21,onBasePower(basePower, source, target, move) {
            if (move.category !== "Status" &&
                !source.isGrounded() &&
                target.isGrounded() &&
                source.hasType(move.type)) {
                this.debug("Afterburner boost");
                return this.chainModify([5325, 4096]);
            }
        },flags:{},name:"Afterburner",rating:3,num:-126,shortDesc:"Ungrounded: STAB attacks and Techno Beam deal 1.3x damage to grounded targets.",desc:"Ungrounded: STAB attacks and Techno Beam deal 1.3x damage to grounded targets."},
skyward:{onSourceAccuracy(accuracy, target, source) {
            const weather = source.effectiveWeather();
            if ([
                "raindance",
                "primordialsea",
                "sunnyday",
                "desolateland",
                "snowscape",
                "hail",
                "sandstorm",
            ].includes(weather)) {
                return true;
            }
            return accuracy;
        },flags:{},name:"Sky Ward",rating:3.5,num:-127,shortDesc:"In rain, sun, snow, hail, or sand, this Pokemon's moves never miss.",desc:"In rain, sun, snow, hail, or sand, this Pokemon's moves never miss."},
progenitor:{onPrepareHit(source, target, move) {
            if (this.effectState.progenitor)
                return;
            if (move.hasBounced || move.flags["futuremove"] || move.sourceEffect === "snatch" || move.callsMove)
                return;
            const type = move.type;
            if (type && type !== "???" && source.getTypes().join() !== type) {
                if (!source.setType(type))
                    return;
                this.effectState.progenitor = true;
                this.add("-start", source, "typechange", type, "[from] ability: Progenitor");
            }
        },flags:{},name:"Progenitor",rating:4,num:-128,desc:"This Pokemon's type changes to the type of the move it is about to use. This effect comes after all effects that change a move's type. Once per switch-in.",shortDesc:"This Pokemon's type changes to the type of the move it is using. Once per switch-in."},
effluence:{onSwitchOut(pokemon) {
            if (!pokemon.status)
                return;
            if (pokemon.showCure === undefined)
                pokemon.showCure = true;
            if (pokemon.showCure)
                this.add("-curestatus", pokemon, pokemon.status, "[from] ability: Effluence");
            pokemon.clearStatus();
            if (!pokemon.showCure)
                pokemon.showCure = undefined;
        },flags:{},name:"Effluence",rating:2,num:-129,shortDesc:"This Pokemon has its non-volatile status condition cured when it switches out.",desc:"This Pokemon has its non-volatile status condition cured when it switches out."},
machinabond:{onAfterUseItem(item, pokemon) {
            if ((pokemon.species.id === "tinkatonbond" ||
                (pokemon.species.id === "tinkaton" &&
                    pokemon.ability === "machinabond")) &&
                pokemon.hp &&
                !pokemon.transformed) {
                this.add("-activate", pokemon, "ability: Machina Bond");
                pokemon.formeChange("Tinkaton-Machina", this.effect, true);
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'gigatonhammer' && attacker.species.name === 'Tinkaton-Machina' && !attacker.transformed) {
                move.basePower = 140;
                delete move.flags['cantusetwice'];
            }
        },flags:{},name:"Machina Bond",rating:4,num:-130,desc:"If this Pokemon is Tinkaton and it uses an item, it becomes Tinkaton-Machina. After transforming, Gigaton Hammer's power changes to 140 and it no longer needs to recharge.",shortDesc:"Item used: becomes Tinkaton-Machina. Gigaton Hammer: no recharge, 140 BP."},
prowlbond:{onFoeSwitchOut(pokemon) {
            let possibleSource = pokemon.adjacentFoes();
            for (const source of possibleSource) {
                if ((source.species.id === "luxraybond" ||
                    (source.species.id === "luxray" && source.ability === "prowlbond")) &&
                    source.hp &&
                    !source.transformed) {
                    this.add('-activate', source, 'ability: Prowl Bond');
                    source.formeChange("Luxray-Prowl", this.effect, true);
                }
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'wildcharge' && attacker.species.name === 'Luxray-Prowl' && !attacker.transformed) {
                move.basePower = 85;
                delete move.recoil;
            }
        },flags:{},name:"Prowl Bond",rating:4,num:-131,desc:"If this Pokemon is Luxray and an opposing Pokemon switches out, it becomes Luxray-Prowl. Wild Charge's BP reduces to 85 and no longer inflicts recoil on the user.",shortDesc:"Foe switches out: become Luxray-Prowl. Wild Charge: 85 BP, no recoil."},
stratabond:{onStart(pokemon) {
            if (this.field.isWeather('sandstorm') &&
                (pokemon.species.id === "torterrabond" ||
                    (pokemon.species.id === "torterra" &&
                        pokemon.ability === "stratabond")) &&
                pokemon.hp &&
                !pokemon.transformed) {
                this.add('-activate', pokemon, 'ability: Strata Bond');
                pokemon.formeChange("Torterra-Strata", this.effect, true);
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'earthquake' && attacker.species.name === 'Torterra-Strata' && !attacker.transformed) {
                if (!move.secondaries)
                    move.secondaries = [];
                move.secondaries.push({
                    chance: 20,
                    boosts: {
                        def: -1,
                    }
                });
            }
        },flags:{},name:"Strata Bond",rating:4,num:-132,desc:"If this Pokemon is Torterra and it switches in while Sandstorm is active, it becomes Torterra-Strata. Earthquake gains a 20% chance to lower hit Pokemon's defense by one stage.",shortDesc:"Sandstorm: become Torterra-Strata. Earthquake gains 20% chance to drop defense."},
ampbond:{onStart(pokemon) {
            if (this.field.isTerrain('electricterrain') && (pokemon.species.id === "vikavoltbond" ||
                (pokemon.species.id === "vikavolt" &&
                    pokemon.ability === "ampbond")) &&
                pokemon.hp &&
                !pokemon.transformed) {
                this.add('-activate', pokemon, 'ability: Amp Bond');
                pokemon.formeChange("Vikavolt-Amp", this.effect, true);
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'zapcannon' && attacker.species.name === 'Vikavolt-Amp' && !attacker.transformed) {
                move.accuracy = 100;
                delete move.secondaries;
            }
        },flags:{},name:"Amp Bond",rating:4,num:-133,desc:"If this Pokemon is Vikavolt, and it switches in while Electric Terrain is active, it becomes Vikavolt-Amp. Zap Cannon becomes 100% accurate and loses the ability to paralyze the targeted Pokemon.",shortDesc:"Electric Terrain: becomes Vikavolt-Amp. Zap Cannon is 100% accurate and no longer paras."},
charmbond:{onFoeDamagingHit(damage, target, source, move) {
            if (!source.abilityState.hitCount)
                source.abilityState.hitCount = 0;
            if ((source.species.id === "cinccino" && source.ability === "charmbond") ||
                source.species.id === "cinccinobond" || source.species.id === "cinccinocharm") {
                source.abilityState.hitCount++;
                if (source.abilityState.hitCount === 5 && (source.species.id === "cinccinobond" || (source.species.id === "cinccino" && source.ability === "charmbond"))) {
                    this.add('-activate', source, 'ability: Charm Bond');
                    source.formeChange('Cinccino-Charm', this.effect, true);
                }
            }
            if (source.abilityState.hitCount >= 4 && target.item !== "covertcloak") {
                target.addVolatile("attract", this.effectState.source);
            }
            this.hint(`target: ${target.name} source: ${source.name} move: ${move.name} nr of hits: ${source.abilityState.hitCount}`);
        },onResidual(target, source, effect) {
            target.abilityState.hitCount = 0;
        },flags:{},name:"Charm Bond",rating:4,num:-134,desc:"If this Pokemon is Cinccino, and it has landed a multihit move that hit 5 times, it becomes Cinccino-Charm. The last hit of Tail Slap gains a 30% chance to infatuate the target.",shortDesc:"5 hit multihit: become Cinccino-Charm. Tail Slap: 30% to infatuate on last hit."},
coralbond:{onStart(pokemon) {
            if (!(pokemon.species.id === "kingdrabond" ||
                (pokemon.species.id === "kingdra" &&
                    pokemon.ability === "coralbond")))
                return;
            const alliesWithUser = pokemon.side.pokemon;
            let waterCounter = 0;
            for (const ally of alliesWithUser) {
                if (ally.hasType('Water')) {
                    waterCounter++;
                }
            }
            if (waterCounter >= 3 && pokemon.hp && !pokemon.transformed) {
                this.add('-activate', pokemon, 'ability: Coral Bond');
                pokemon.formeChange('Kingdra-Coral', this.effect, true);
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'hydropump' && attacker.species.name === 'Kingdra-Coral' && !attacker.transformed) {
                move.basePower = 120;
                move.accuracy = true;
            }
        },flags:{},name:"Coral Bond",rating:4,num:-135,desc:"If this Pokemon is Kingdra and there are 2 or more Water-type Pokemon on your team, it becomes Kingdra-Coral. Hydro Pump no longer misses and its power is increased to 120.",shortDesc:"2+ water-types on team: becomes Kingdra-Coral. Hydro Pump: can't miss, 120 BP."},
crushbond:{onSourceDamagingHit(damage, defender, attacker, move) {
            if (move.id === 'crabhammer' && (attacker.species.id === "crawdauntbond" ||
                (attacker.species.id === "crawdaunt" &&
                    attacker.ability === "crushbond")) &&
                attacker.hp &&
                !attacker.transformed) {
                this.add('-activate', attacker, 'ability: Crush Bond');
                attacker.formeChange('Crawdaunt-Crush', this.effect, true);
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'crabhammer' && attacker.species.name === 'Crawdaunt-Crush' && !attacker.transformed) {
                move.accuracy = 100;
                if (!move.secondaries)
                    move.secondaries = [];
                move.secondaries.push({
                    chance: 100,
                    volatileStatus: "healblock",
                });
            }
        },flags:{},name:"Crush Bond",rating:4,num:-136,desc:"If this Pokemon is Crawdaunt and it successfully uses Crabhammer, it becomes Crawdaunt-Crush. Crabhammer is now 100% accurate and applies 2 turns of Heal Block.",shortDesc:"Lands Crabhammer: becomes Crawdaunt-Crush. Crabhammer is 100% accurate and heal blocks."},
fangbond:{onUpdate(pokemon) {
            if ((pokemon.status === "psn" || pokemon.status === "tox") && (pokemon.species.id === 'gliscorbond' || (pokemon.species.id === 'gliscor' && pokemon.ability === 'fangbond')) && pokemon.hp && !pokemon.transformed) {
                this.add("-activate", pokemon, "ability: Fang Bond");
                pokemon.formeChange('Gliscor-Fang', this.effect, true);
                pokemon.cureStatus();
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'poisonjab' && attacker.species.name === 'Gliscor-Fang' && !attacker.transformed) {
                move.basePower = 90;
                if (move.secondaries) {
                    for (const secondary of move.secondaries) {
                        if (secondary.chance)
                            secondary.chance = 50;
                    }
                }
            }
        },flags:{},name:"Fang Bond",rating:4,num:-137,desc:"If this Pokemon is Gliscor and it becomes afflicted with Poison or Toxic Poison, it becomes Gliscor-Fang. Poison Jab now has a 50% chance to poison and its power increases to 90.",shortDesc:"Poisoned: become Gliscor-Fang. Poison Jab is 90 BP and has a 50% psn chance."},
cellbond:{onAfterMove(target, source, move) {
            if (move.id === 'recover' && (source.species.id === "reuniclusbond" ||
                (source.species.id === "reuniclus" &&
                    source.ability === "cellbond")) &&
                source.hp &&
                !source.transformed) {
                this.add('-activate', source, 'ability: Cell Bond');
                source.formeChange('Reuniclus-Cell', this.effect, true);
            }
        },onModifyMove(move, attacker) {
            move.callsMove = true;
        },flags:{},name:"Cell Bond",rating:4,num:-138,desc:"If this Pokemon is Reuniclus and it successfully uses Recover, it becomes Reuniclus-Cell. Upon using Recover, this Pokemon will also use the most recently used move, similar to Copycat.",shortDesc:"Use Recover: become Reuniclus-Cell. Recover copies last used move."},
afterimage:{onDamagingHit(damage, target, source, move) {
            this.effectState.hitTurn = this.turn;
        },onAfterSubDamage(damage, target, source, move) {
            this.effectState.hitTurn = this.turn;
        },onResidualOrder:28,onResidualSubOrder:2,onResidual(pokemon) {
            if (this.effectState.hitTurn === this.turn)
                return;
            if (!pokemon.moveThisTurn)
                return;
            this.add('-activate', pokemon, 'ability: Afterimage');
            this.actions.useMove('iceshard', pokemon);
        },flags:{},name:"Afterimage",rating:3,num:-139,desc:"At the end of each turn, this Pokemon uses Ice Shard if it used a move during that turn and neither it nor its substitute was hit by a damaging move during that turn. A move that misses or fails still counts, but being prevented from moving does not. Ice Shard is used even if this Pokemon does not know it, and no PP is spent.",shortDesc:"End of turn: uses Ice Shard if it used a move and neither it nor its substitute was hit by an attack."},
syzygy:{onStart(pokemon) {
            if (pokemon.m.planets)
                return;
            pokemon.m.planets = 1;
            this.add('-activate', pokemon, 'ability: Syzygy');
        },onResidualOrder:28,onResidualSubOrder:2,onResidual(pokemon) {
            const planets = pokemon.m.planets || 1;
            if (!pokemon.activeTurns || planets >= 8)
                return;
            pokemon.m.planets = planets + 1;
            this.add('-activate', pokemon, 'ability: Syzygy');
        },onModifyDamage(damage, source, target, move) {
            return this.chainModify([100 + 5 * (source.m.planets || 1), 100]);
        },flags:{},name:"Syzygy",rating:4,num:-140,desc:"This Pokemon starts with one planet and gains one at the end of each turn it is active, up to eight. Each planet increases the damage of this Pokemon's moves by 5%. Switching out keeps the planets.",shortDesc:"Gains a planet each turn, up to 8. Each planet: moves deal 5% more damage. Kept on switch."},
aurabond:{onSourceAfterFaint(length, target, source, effect) {
            if (effect?.effectType !== "Move") {
                return;
            }
            if ((source.species.id === "lucariodelta" &&
                source.ability === "aurabond") &&
                source.hp &&
                !source.transformed &&
                source.side.foePokemonLeft()) {
                this.add("-activate", source, "ability: Aura Bond");
                source.formeChange("Lucario-Delta-Aura", this.effect, true);
            }
        },flags:{},name:"Aura Bond",rating:4,num:-141,desc:"After KOing a Pokemon, if this Pokemon is Lucario-Delta, it transforms into Lucario-Delta-Aura. While in the Aura form, Cryorb Rush will not fail after missing, continuing onto the next hit until all 7 hits have been attempted.",shortDesc:"After KOing a Pokemon: becomes Lucario-Delta-Aura. Cryorb Rush: continues after miss."},
gracebond:{onAfterMove(attacker, defender, move) {
            if (move.id === 'quadrakick' && ((attacker.species.id === "blazikendelta" &&
                attacker.ability === "gracebond")) &&
                attacker.hp &&
                !attacker.transformed) {
                this.add('-activate', attacker, 'ability: Grace Bond');
                attacker.formeChange('Blaziken-Delta-Grace', this.effect, true);
            }
        },onModifyMove(move, attacker) {
            if (move.id === 'quadrakick' && attacker.species.name === 'Blaziken-Delta-Grace' && !attacker.transformed) {
                move.basePower = 25;
            }
        },onSourceTryAddVolatile(status, target, source, sourceEffect) {
            if (status.id === "confusion" && this.activeMove?.name === 'Quadra Kick' && source.species.name === "Blaziken-Delta-Grace") {
                source.battle.boost({ spe: 1 }, source);
            }
        },flags:{},name:"Grace Bond",rating:4,num:-142,desc:"Upon landing Quadra Kick, if this Pokemon is Blaziken-Delta, it transforms into Blaziken-Delta Grace. Quadra Kick's power increases to 25, and increases the user's speed by one stage if it confuses the target.",shortDesc:"Used Quadra Kick: Become Blaziken-Delta-Grace. Quadra Kick: 25 BP, +Spe on confuse."}};
