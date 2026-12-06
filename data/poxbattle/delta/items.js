// Built from Delta Showdown (github.com/deadslayer9000/pokemon-showdown, MIT licence, see LICENSE-delta-showdown) at 2026-12-06
exports.BattleItems = {abilityshield:{name:"Ability Shield",spritenum:746,fling:{basePower:30},ignoreKlutz:true,num:1881,gen:9,shortDesc:"Holder's Ability cannot be changed, suppressed, or ignored by any effect.",desc:"Holder's Ability cannot be changed, suppressed, or ignored by any effect."},
abomasite:{name:"Abomasite",spritenum:575,megaStone:{Abomasnow:"Abomasnow-Mega"},itemUser:["Abomasnow"],num:674,gen:6,isNonstandard:"Past",shortDesc:"If held by an Abomasnow, this item allows it to Mega Evolve in battle.",desc:"If held by an Abomasnow, this item allows it to Mega Evolve in battle."},
absolite:{name:"Absolite",spritenum:576,megaStone:{Absol:"Absol-Mega"},itemUser:["Absol"],num:677,gen:6,isNonstandard:"Past",shortDesc:"If held by an Absol, this item allows it to Mega Evolve in battle.",desc:"If held by an Absol, this item allows it to Mega Evolve in battle."},
absolitez:{name:"Absolite Z",spritenum:16,megaStone:{Absol:"Absol-Mega-Z"},itemUser:["Absol"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2638,gen:9,shortDesc:"If held by an Absol, this item allows it to Mega Evolve in battle.",desc:"If held by an Absol, this item allows it to Mega Evolve in battle."},
absorbbulb:{name:"Absorb Bulb",spritenum:2,fling:{basePower:30},boosts:{spa:1},num:545,gen:5,shortDesc:"Raises holder's Sp. Atk by 1 stage if hit by a Water-type attack. Single use.",desc:"Raises holder's Sp. Atk by 1 stage if hit by a Water-type attack. Single use."},
flareabsovoiriumz:{name:"Flare Absovoirium Z",spritenum:644,onTakeItem:false,zMove:"Perilous Divider",zMoveFrom:"Doomcutter",itemUser:["Absovoir-Flare"],num:-49,shortDesc:"If held by a Flare-Absovoir with Doomcutter, allows it to use Perilous Divider.",desc:"If held by a Flare-Absovoir with Doomcutter, allows it to use Perilous Divider."},
plasmaabsovoiriumz:{name:"Plasma Absovoirium Z",spritenum:646,onTakeItem:false,zMove:"Perilous Starfall",zMoveFrom:"Doomfall",itemUser:["Absovoir-Plasma"],num:-50,shortDesc:"IF held by a Plasma-Absovoir with Doomfall, allows it to use Perilous Starfall.",desc:"IF held by a Plasma-Absovoir with Doomfall, allows it to use Perilous Starfall."},
adamantcrystal:{name:"Adamant Crystal",spritenum:741,onBasePowerPriority:15,forcedForme:"Dialga-Origin",itemUser:["Dialga-Origin"],num:1777,gen:8,shortDesc:"If held by a Dialga, its Steel- and Dragon-type attacks have 1.2x power.",desc:"If held by a Dialga, its Steel- and Dragon-type attacks have 1.2x power."},
adamantorb:{name:"Adamant Orb",spritenum:4,fling:{basePower:60},onBasePowerPriority:15,itemUser:["Dialga"],num:135,gen:4,shortDesc:"If held by a Dialga, its Steel- and Dragon-type attacks have 1.2x power.",desc:"If held by a Dialga, its Steel- and Dragon-type attacks have 1.2x power."},
adrenalineorb:{name:"Adrenaline Orb",spritenum:660,fling:{basePower:30},boosts:{spe:1},num:846,gen:7,shortDesc:"Raises holder's Speed by 1 stage if it gets affected by Intimidate. Single use.",desc:"Raises holder's Speed by 1 stage if it gets affected by Intimidate. Single use."},
aerodactylite:{name:"Aerodactylite",spritenum:577,megaStone:{Aerodactyl:"Aerodactyl-Mega"},itemUser:["Aerodactyl"],num:672,gen:6,isNonstandard:"Past",shortDesc:"If held by an Aerodactyl, this item allows it to Mega Evolve in battle.",desc:"If held by an Aerodactyl, this item allows it to Mega Evolve in battle."},
aggronite:{name:"Aggronite",spritenum:578,megaStone:{Aggron:"Aggron-Mega"},itemUser:["Aggron"],num:667,gen:6,isNonstandard:"Past",shortDesc:"If held by an Aggron, this item allows it to Mega Evolve in battle.",desc:"If held by an Aggron, this item allows it to Mega Evolve in battle."},
aguavberry:{name:"Aguav Berry",spritenum:5,isBerry:true,naturalGift:{basePower:80,type:"Dragon"},num:162,gen:3,shortDesc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -SpD Nature. Single use.",desc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -SpD Nature. Single use."},
airballoon:{name:"Air Balloon",spritenum:6,fling:{basePower:10},num:541,gen:5,shortDesc:"Holder is immune to Ground-type attacks. Pops when holder is hit.",desc:"Holder is immune to Ground-type attacks. Pops when holder is hit."},
alakazite:{name:"Alakazite",spritenum:579,megaStone:{Alakazam:"Alakazam-Mega"},itemUser:["Alakazam"],num:679,gen:6,isNonstandard:"Past",shortDesc:"If held by an Alakazam, this item allows it to Mega Evolve in battle.",desc:"If held by an Alakazam, this item allows it to Mega Evolve in battle."},
aloraichiumz:{name:"Aloraichium Z",spritenum:655,onTakeItem:false,zMove:"Stoked Sparksurfer",zMoveFrom:"Thunderbolt",itemUser:["Raichu-Alola"],num:803,gen:7,isNonstandard:"Past",shortDesc:"If held by an Alolan Raichu with Thunderbolt, it can use Stoked Sparksurfer.",desc:"If held by an Alolan Raichu with Thunderbolt, it can use Stoked Sparksurfer."},
altarianite:{name:"Altarianite",spritenum:615,megaStone:{Altaria:"Altaria-Mega"},itemUser:["Altaria"],num:755,gen:6,isNonstandard:"Past",shortDesc:"If held by an Altaria, this item allows it to Mega Evolve in battle.",desc:"If held by an Altaria, this item allows it to Mega Evolve in battle."},
ancientgeniumz:{name:"Ancientgenium Z",spritenum:641,onTakeItem:false,zMove:"Rebirth",zMoveFrom:"Psystrike",itemUser:["Ancient Gene"],num:-21,shortDesc:"If held by an Ancient Gene with Psystrike, it can use Rebirth.",desc:"If held by an Ancient Gene with Psystrike, it can use Rebirth."},
ampharosite:{name:"Ampharosite",spritenum:580,megaStone:{Ampharos:"Ampharos-Mega"},itemUser:["Ampharos"],num:658,gen:6,isNonstandard:"Past",shortDesc:"If held by an Ampharos, this item allows it to Mega Evolve in battle.",desc:"If held by an Ampharos, this item allows it to Mega Evolve in battle."},
apicotberry:{name:"Apicot Berry",spritenum:10,isBerry:true,naturalGift:{basePower:100,type:"Ground"},num:205,gen:3,shortDesc:"Raises holder's Sp. Def by 1 stage when at 1/4 max HP or less. Single use.",desc:"Raises holder's Sp. Def by 1 stage when at 1/4 max HP or less. Single use."},
armorfossil:{name:"Armor Fossil",spritenum:12,fling:{basePower:100},num:104,gen:4,isNonstandard:"Past",shortDesc:"Can be revived into Shieldon.",desc:"Can be revived into Shieldon."},
aspearberry:{name:"Aspear Berry",spritenum:13,isBerry:true,naturalGift:{basePower:80,type:"Ice"},num:153,gen:3,shortDesc:"Holder is cured if it is frozen. Single use.",desc:"Holder is cured if it is frozen. Single use."},
assaultvest:{name:"Assault Vest",spritenum:581,fling:{basePower:80},onModifySpDPriority:1,num:640,gen:6,shortDesc:"Holder's Sp. Def is 1.5x, but it can only select damaging moves.",desc:"Holder's Sp. Def is 1.5x, but it can only select damaging moves."},
atomdustoxiumz:{name:"Atom Dustoxium Z",spritenum:646,onTakeItem:false,zMove:"Complete Takeover",zMoveFrom:"Dark Pulse",itemUser:["Dustox-ATOM"],num:-33,shortDesc:"If Held by Dustox-ATOM with Dark Pulse, it can use Complete Takeover",desc:"If Held by Dustox-ATOM with Dark Pulse, it can use Complete Takeover"},
atomgalladite:{name:"Atom Galladite",spritenum:616,megaStone:{"Gallade-ATOM":"Gallade-ATOM-Mega"},onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },itemUser:["Gallade-ATOM"],num:-35,shortDesc:"If held by a Gallade-ATOM, this item allows it to Mega Evolve in battle.",desc:"If held by a Gallade-ATOM, this item allows it to Mega Evolve in battle."},
atomgardevoirite:{name:"Atom Gardevoirite",spritenum:587,megaStone:{"Gardevoir-ATOM":"Gardevoir-ATOM-Mega"},onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },itemUser:["Gardevoir-ATOM"],num:-36,shortDesc:"If held by a Gardevoir-ATOM, this item allows it to Mega Evolve in battle.",desc:"If held by a Gardevoir-ATOM, this item allows it to Mega Evolve in battle."},
atomlopunniumz:{name:"Atom Lopunnium Z",spritenum:648,onTakeItem:false,zMove:"Roundhouse Eclipse",zMoveFrom:"Crescent Heel",itemUser:["Lopunny-ATOM"],num:-37,shortDesc:"If Held by Lopunny-ATOM with Crescent Heel, it can use Roundhouse Eclipse",desc:"If Held by Lopunny-ATOM with Crescent Heel, it can use Roundhouse Eclipse"},
atomslakothiumz:{name:"Atom Slakothium Z",spritenum:641,onTakeItem:false,zMove:"Wormhole Rush",zMoveFrom:"Teleport",itemUser:["Slakoth-ATOM"],num:-34,shortDesc:"If Held by Slakoth-ATOM with Teleport, it can use Wormhole Rush",desc:"If Held by Slakoth-ATOM with Teleport, it can use Wormhole Rush"},
atomtandemausiumz:{name:"Atom Tandemausium Z",spritenum:644,zMove:"Household Trifecta",zMoveFrom:"Beam Roulette",itemUser:["Tandemaus-ATOM"],num:-39,shortDesc:"If Held by Tandemaus-ATOM with Beam Roulette, it can use Household Trifecta.",desc:"If Held by Tandemaus-ATOM with Beam Roulette, it can use Household Trifecta."},
atomwynautiumz:{name:"Atom Wynautium Z",spritenum:636,onTakeItem:false,zMove:"Collapsing Club Press",zMoveFrom:"Ice Hammer",itemUser:["Wynaut-ATOM"],num:-38,shortDesc:"If Held by Wynaut-ATOM with Ice Hammer, it can use Collapsing Club Press.",desc:"If Held by Wynaut-ATOM with Ice Hammer, it can use Collapsing Club Press."},
atomterapagosiumz:{name:"Atom Terapagosium Z",spritenum:631,onTakeItem:false,zMove:"Astral Burst",zMoveFrom:"Zenith Storm",itemUser:["Terapagos-ATOM","Terapagos-ATOM-Cosmic"],num:-39,shortDesc:"If held by Terapagos-ATOM with Zenith Storm, it can use Astral Burst.",desc:"If held by Terapagos-ATOM with Zenith Storm, it can use Astral Burst."},
galacticterapagosiumz:{name:"Galactic Terapagosium Z",spritenum:631,onTakeItem:false,zMove:"Universe Expansion",zMoveFrom:"Zenith Storm",itemUser:["Terapagos-ATOM","Terapagos-ATOM-Cosmic"],num:-40,shortDesc:"If held by Terapagos-ATOM with Zenith Storm, it can use Universe Expansion.",desc:"If held by Terapagos-ATOM with Zenith Storm, it can use Universe Expansion."},
atommewniumz:{name:"Atom Mewnium Z",spritenum:658,onTakeItem:false,zMove:"Total Cell Necrosis",zMoveFrom:"Gene Splice",itemUser:["Mew-ATOM"],num:-41,shortDesc:"If held by Mew-ATOM with Gene Splice, it can use Total Cell Necrosis.",desc:"If held by Mew-ATOM with Gene Splice, it can use Total Cell Necrosis."},
audinite:{name:"Audinite",spritenum:617,megaStone:{Audino:"Audino-Mega"},itemUser:["Audino"],num:757,gen:6,isNonstandard:"Past",shortDesc:"If held by an Audino, this item allows it to Mega Evolve in battle.",desc:"If held by an Audino, this item allows it to Mega Evolve in battle."},
auspiciousarmor:{name:"Auspicious Armor",spritenum:753,fling:{basePower:30},num:2344,gen:9,shortDesc:"Evolves Charcadet into Armarouge when used.",desc:"Evolves Charcadet into Armarouge when used."},
babiriberry:{name:"Babiri Berry",spritenum:17,isBerry:true,naturalGift:{basePower:80,type:"Steel"},num:199,gen:4,shortDesc:"Halves damage taken from a supereffective Steel-type attack. Single use.",desc:"Halves damage taken from a supereffective Steel-type attack. Single use."},
banettite:{name:"Banettite",spritenum:582,megaStone:{Banette:"Banette-Mega"},itemUser:["Banette"],num:668,gen:6,isNonstandard:"Past",shortDesc:"If held by a Banette, this item allows it to Mega Evolve in battle.",desc:"If held by a Banette, this item allows it to Mega Evolve in battle."},
barbaracite:{name:"Barbaracite",spritenum:564,megaStone:{Barbaracle:"Barbaracle-Mega"},itemUser:["Barbaracle"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2581,gen:9,shortDesc:"If held by a Barbaracle, this item allows it to Mega Evolve in battle.",desc:"If held by a Barbaracle, this item allows it to Mega Evolve in battle."},
baxcalibrite:{name:"Baxcalibrite",spritenum:0,megaStone:{Baxcalibur:"Baxcalibur-Mega"},itemUser:["Baxcalibur"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2648,gen:9},
beastball:{name:"Beast Ball",spritenum:661,num:851,gen:7,isPokeball:true,shortDesc:"A special Poke Ball designed to catch Ultra Beasts.",desc:"A special Poke Ball designed to catch Ultra Beasts."},
beedrillite:{name:"Beedrillite",spritenum:628,megaStone:{Beedrill:"Beedrill-Mega"},itemUser:["Beedrill"],num:770,gen:6,isNonstandard:"Past",shortDesc:"If held by a Beedrill, this item allows it to Mega Evolve in battle.",desc:"If held by a Beedrill, this item allows it to Mega Evolve in battle."},
belueberry:{name:"Belue Berry",spritenum:21,isBerry:true,naturalGift:{basePower:100,type:"Electric"},onEat:false,num:183,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
berryjuice:{name:"Berry Juice",spritenum:22,fling:{basePower:30},num:43,gen:2,isNonstandard:"Past",shortDesc:"Restores 20 HP when at 1/2 max HP or less. Single use.",desc:"Restores 20 HP when at 1/2 max HP or less. Single use."},
berrysweet:{name:"Berry Sweet",spritenum:706,fling:{basePower:10},num:1111,gen:8,shortDesc:"Evolves Milcery into Alcremie when held and spun around.",desc:"Evolves Milcery into Alcremie when held and spun around."},
bignugget:{name:"Big Nugget",spritenum:27,fling:{basePower:130},num:581,gen:5,shortDesc:"A big nugget of pure gold that gives off a lustrous gleam.",desc:"A big nugget of pure gold that gives off a lustrous gleam."},
bigroot:{name:"Big Root",spritenum:29,fling:{basePower:10},onTryHealPriority:1,num:296,gen:4,shortDesc:"Holder gains 1.3x HP from draining/Aqua Ring/Ingrain/Leech Seed/Strength Sap.",desc:"Holder gains 1.3x HP from draining/Aqua Ring/Ingrain/Leech Seed/Strength Sap."},
bindingband:{name:"Binding Band",spritenum:31,fling:{basePower:30},num:544,gen:5,shortDesc:"Holder's partial-trapping moves deal 1/6 max HP per turn instead of 1/8.",desc:"Holder's partial-trapping moves deal 1/6 max HP per turn instead of 1/8."},
blackbelt:{name:"Black Belt",spritenum:32,fling:{basePower:30},onBasePowerPriority:15,num:241,gen:2,shortDesc:"Holder's Fighting-type attacks have 1.2x power.",desc:"Holder's Fighting-type attacks have 1.2x power."},
blackglasses:{name:"Black Glasses",spritenum:35,fling:{basePower:30},onBasePowerPriority:15,num:240,gen:2,shortDesc:"Holder's Dark-type attacks have 1.2x power.",desc:"Holder's Dark-type attacks have 1.2x power."},
blacksludge:{name:"Black Sludge",spritenum:34,fling:{basePower:30},onResidualOrder:5,onResidualSubOrder:4,num:281,gen:4,shortDesc:"Each turn, if holder is a Poison type, restores 1/16 max HP; loses 1/8 if not.",desc:"Each turn, if holder is a Poison type, restores 1/16 max HP; loses 1/8 if not."},
blastoisinite:{name:"Blastoisinite",spritenum:583,megaStone:{Blastoise:"Blastoise-Mega"},itemUser:["Blastoise"],num:661,gen:6,isNonstandard:"Past",shortDesc:"If held by a Blastoise, this item allows it to Mega Evolve in battle.",desc:"If held by a Blastoise, this item allows it to Mega Evolve in battle."},
blazikenite:{name:"Blazikenite",spritenum:584,megaStone:{Blaziken:"Blaziken-Mega"},itemUser:["Blaziken"],num:664,gen:6,isNonstandard:"Past",shortDesc:"If held by a Blaziken, this item allows it to Mega Evolve in battle.",desc:"If held by a Blaziken, this item allows it to Mega Evolve in battle."},
blueorb:{name:"Blue Orb",spritenum:41,onSwitchInPriority:-1,itemUser:["Kyogre"],isPrimalOrb:true,num:535,gen:6,isNonstandard:"Past",shortDesc:"If held by a Kyogre, this item triggers its Primal Reversion in battle.",desc:"If held by a Kyogre, this item triggers its Primal Reversion in battle."},
blukberry:{name:"Bluk Berry",spritenum:44,isBerry:true,naturalGift:{basePower:90,type:"Fire"},onEat:false,num:165,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
blunderpolicy:{name:"Blunder Policy",spritenum:716,fling:{basePower:80},num:1121,gen:8,shortDesc:"If the holder misses due to accuracy, its Speed is raised by 2 stages. Single use.",desc:"If the holder misses due to accuracy, its Speed is raised by 2 stages. Single use."},
boosterenergy:{name:"Booster Energy",spritenum:745,fling:{basePower:30},onSwitchInPriority:-2,num:1880,gen:9,shortDesc:"Activates the Protosynthesis or Quark Drive Abilities. Single use.",desc:"Activates the Protosynthesis or Quark Drive Abilities. Single use."},
bottlecap:{name:"Bottle Cap",spritenum:696,fling:{basePower:30},num:795,gen:7,shortDesc:"Used for Hyper Training. One of a Pokemon's stats is calculated with an IV of 31.",desc:"Used for Hyper Training. One of a Pokemon's stats is calculated with an IV of 31."},
brewliumz:{name:"Brewlium Z",spritenum:648,onTakeItem:false,zMove:"Exalted Potion",zMoveFrom:"Bizarre Elixir",itemUser:["Brewloom"],num:-20,shortDesc:"If held by a Brewloom with Bizarre Elixir, it can use Exalted Potion.",desc:"If held by a Brewloom with Bizarre Elixir, it can use Exalted Potion."},
brightpowder:{name:"Bright Powder",spritenum:51,fling:{basePower:10},onModifyAccuracyPriority:-2,num:213,gen:2,shortDesc:"The accuracy of attacks against the holder is 0.9x.",desc:"The accuracy of attacks against the holder is 0.9x."},
buggem:{name:"Bug Gem",spritenum:53,isGem:true,num:558,gen:5,shortDesc:"Holder's first successful Bug-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Bug-type attack will have 1.3x power. Single use."},
buginiumz:{name:"Buginium Z",spritenum:642,onPlate:"Bug",onTakeItem:false,zMove:true,zMoveType:"Bug",forcedForme:"Arceus-Bug",num:787,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Bug move, this item allows it to use a Bug Z-Move.",desc:"If holder has a Bug move, this item allows it to use a Bug Z-Move."},
bugmemory:{name:"Bug Memory",spritenum:673,onMemory:"Bug",forcedForme:"Silvally-Bug",itemUser:["Silvally-Bug"],num:909,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Bug type.",desc:"Holder's Multi-Attack is Bug type."},
burndrive:{name:"Burn Drive",spritenum:54,onDrive:"Fire",forcedForme:"Genesect-Burn",itemUser:["Genesect-Burn"],num:118,gen:5,isNonstandard:"Past",shortDesc:"Holder's Techno Blast is Fire type.",desc:"Holder's Techno Blast is Fire type."},
cameruptite:{name:"Cameruptite",spritenum:625,megaStone:{Camerupt:"Camerupt-Mega"},itemUser:["Camerupt"],num:767,gen:6,isNonstandard:"Past",shortDesc:"If held by a Camerupt, this item allows it to Mega Evolve in battle.",desc:"If held by a Camerupt, this item allows it to Mega Evolve in battle."},
cellbattery:{name:"Cell Battery",spritenum:60,fling:{basePower:30},boosts:{atk:1},num:546,gen:5,shortDesc:"Raises holder's Attack by 1 if hit by an Electric-type attack. Single use.",desc:"Raises holder's Attack by 1 if hit by an Electric-type attack. Single use."},
chandelurite:{name:"Chandelurite",spritenum:28,megaStone:{Chandelure:"Chandelure-Mega"},itemUser:["Chandelure"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2574,gen:9,shortDesc:"If held by a Chandelure, this item allows it to Mega Evolve in battle.",desc:"If held by a Chandelure, this item allows it to Mega Evolve in battle."},
charcoal:{name:"Charcoal",spritenum:61,fling:{basePower:30},onBasePowerPriority:15,num:249,gen:2,shortDesc:"Holder's Fire-type attacks have 1.2x power.",desc:"Holder's Fire-type attacks have 1.2x power."},
charizarditex:{name:"Charizardite X",spritenum:585,megaStone:{Charizard:"Charizard-Mega-X"},itemUser:["Charizard"],num:660,gen:6,isNonstandard:"Past",shortDesc:"If held by a Charizard, this item allows it to Mega Evolve in battle.",desc:"If held by a Charizard, this item allows it to Mega Evolve in battle."},
charizarditey:{name:"Charizardite Y",spritenum:586,megaStone:{Charizard:"Charizard-Mega-Y"},itemUser:["Charizard"],num:678,gen:6,isNonstandard:"Past",shortDesc:"If held by a Charizard, this item allows it to Mega Evolve in battle.",desc:"If held by a Charizard, this item allows it to Mega Evolve in battle."},
chartiberry:{name:"Charti Berry",spritenum:62,isBerry:true,naturalGift:{basePower:80,type:"Rock"},num:195,gen:4,shortDesc:"Halves damage taken from a supereffective Rock-type attack. Single use.",desc:"Halves damage taken from a supereffective Rock-type attack. Single use."},
cheriberry:{name:"Cheri Berry",spritenum:63,isBerry:true,naturalGift:{basePower:80,type:"Fire"},num:149,gen:3,shortDesc:"Holder cures itself if it is paralyzed. Single use.",desc:"Holder cures itself if it is paralyzed. Single use."},
cherishball:{name:"Cherish Ball",spritenum:64,num:16,gen:4,isPokeball:true,isNonstandard:"Unobtainable",shortDesc:"A rare Poke Ball that has been crafted to commemorate an occasion.",desc:"A rare Poke Ball that has been crafted to commemorate an occasion."},
chesnaughtite:{name:"Chesnaughtite",spritenum:18,megaStone:{Chesnaught:"Chesnaught-Mega"},itemUser:["Chesnaught"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2575,gen:9,shortDesc:"If held by a Chesnaught, this item allows it to Mega Evolve in battle.",desc:"If held by a Chesnaught, this item allows it to Mega Evolve in battle."},
chestoberry:{name:"Chesto Berry",spritenum:65,isBerry:true,naturalGift:{basePower:80,type:"Water"},num:150,gen:3,shortDesc:"Holder wakes up if it is asleep. Single use.",desc:"Holder wakes up if it is asleep. Single use."},
chilanberry:{name:"Chilan Berry",spritenum:66,isBerry:true,naturalGift:{basePower:80,type:"Normal"},num:200,gen:4,shortDesc:"Halves damage taken from a Normal-type attack. Single use.",desc:"Halves damage taken from a Normal-type attack. Single use."},
chilldrive:{name:"Chill Drive",spritenum:67,onDrive:"Ice",forcedForme:"Genesect-Chill",itemUser:["Genesect-Chill"],num:119,gen:5,isNonstandard:"Past",shortDesc:"Holder's Techno Blast is Ice type.",desc:"Holder's Techno Blast is Ice type."},
chimechite:{name:"Chimechite",spritenum:19,megaStone:{Chimecho:"Chimecho-Mega"},itemUser:["Chimecho"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2637,gen:9},
chippedpot:{name:"Chipped Pot",spritenum:720,fling:{basePower:80},num:1254,gen:8,shortDesc:"Evolves Sinistea-Antique into Polteageist-Antique when used.",desc:"Evolves Sinistea-Antique into Polteageist-Antique when used."},
choiceband:{name:"Choice Band",spritenum:68,fling:{basePower:10},onModifyAtkPriority:1,isChoice:true,num:220,gen:3,shortDesc:"Holder's Attack is 1.5x, but it can only select the first move it executes.",desc:"Holder's Attack is 1.5x, but it can only select the first move it executes."},
choicescarf:{name:"Choice Scarf",spritenum:69,fling:{basePower:10},isChoice:true,num:287,gen:4,shortDesc:"Holder's Speed is 1.5x, but it can only select the first move it executes.",desc:"Holder's Speed is 1.5x, but it can only select the first move it executes."},
choicespecs:{name:"Choice Specs",spritenum:70,fling:{basePower:10},onModifySpAPriority:1,isChoice:true,num:297,gen:4,shortDesc:"Holder's Sp. Atk is 1.5x, but it can only select the first move it executes.",desc:"Holder's Sp. Atk is 1.5x, but it can only select the first move it executes."},
chopleberry:{name:"Chople Berry",spritenum:71,isBerry:true,naturalGift:{basePower:80,type:"Fighting"},num:189,gen:4,shortDesc:"Halves damage taken from a supereffective Fighting-type attack. Single use.",desc:"Halves damage taken from a supereffective Fighting-type attack. Single use."},
clawfossil:{name:"Claw Fossil",spritenum:72,fling:{basePower:100},num:100,gen:3,isNonstandard:"Past",shortDesc:"Can be revived into Anorith.",desc:"Can be revived into Anorith."},
clearamulet:{name:"Clear Amulet",spritenum:747,fling:{basePower:30},onTryBoostPriority:1,num:1882,gen:9,shortDesc:"Prevents other Pokemon from lowering the holder's stat stages.",desc:"Prevents other Pokemon from lowering the holder's stat stages."},
clefablite:{name:"Clefablite",spritenum:544,megaStone:{Clefable:"Clefable-Mega"},itemUser:["Clefable"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2559,gen:9,shortDesc:"If held by a Clefable, this item allows it to Mega Evolve in battle.",desc:"If held by a Clefable, this item allows it to Mega Evolve in battle."},
cloversweet:{name:"Clover Sweet",spritenum:707,fling:{basePower:10},num:1112,gen:8,shortDesc:"Evolves Milcery into Alcremie when held and spun around.",desc:"Evolves Milcery into Alcremie when held and spun around."},
cobaberry:{name:"Coba Berry",spritenum:76,isBerry:true,naturalGift:{basePower:80,type:"Flying"},num:192,gen:4,shortDesc:"Halves damage taken from a supereffective Flying-type attack. Single use.",desc:"Halves damage taken from a supereffective Flying-type attack. Single use."},
colburberry:{name:"Colbur Berry",spritenum:78,isBerry:true,naturalGift:{basePower:80,type:"Dark"},num:198,gen:4,shortDesc:"Halves damage taken from a supereffective Dark-type attack. Single use.",desc:"Halves damage taken from a supereffective Dark-type attack. Single use."},
cornerstonemask:{name:"Cornerstone Mask",spritenum:758,fling:{basePower:60},onBasePowerPriority:15,forcedForme:"Ogerpon-Cornerstone",itemUser:["Ogerpon-Cornerstone"],num:2406,gen:9,shortDesc:"Ogerpon-Cornerstone: 1.2x power attacks; Terastallize to gain Embody Aspect.",desc:"Ogerpon-Cornerstone: 1.2x power attacks; Terastallize to gain Embody Aspect."},
cornnberry:{name:"Cornn Berry",spritenum:81,isBerry:true,naturalGift:{basePower:90,type:"Bug"},onEat:false,num:175,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
corrosiveseed:{name:"Corrosive Seed",spritenum:665,fling:{basePower:10},onSwitchInPriority:-1,onStart(pokemon) {
            if (!pokemon.ignoringItem() &&
                this.field.isTerrain("corrosiveterrain")) {
                pokemon.useItem();
            }
        },onTerrainChange(pokemon) {
            if (this.field.isTerrain("corrosiveterrain")) {
                pokemon.useItem();
            }
        },boosts:{spd:1},num:-22,shortDesc:"If the Terrain is Corrosive Terrain, raises holder' Sp. Def by 1 stage. Single use.",desc:"If the Terrain is Corrosive Terrain, raises holder' Sp. Def by 1 stage. Single use."},
coverfossil:{name:"Cover Fossil",spritenum:85,fling:{basePower:100},num:572,gen:5,isNonstandard:"Past",shortDesc:"Can be revived into Tirtouga.",desc:"Can be revived into Tirtouga."},
covertcloak:{name:"Covert Cloak",spritenum:750,fling:{basePower:30},num:1885,gen:9,desc:"The holder is not affected by the secondary effect of another Pokemon's attack. Attacks with secondary effects that are prevented include those with a chance (even 100%) to paralyze, sleep, freeze, burn, poison, confuse, cause the holder to flinch, cause the holder's stat stages to be lowered, as well as Anchor Shot, Eerie Spell, Fling, Psychic Noise, Salt Cure, Spirit Shackle, Syrup Bomb, and Throat Chop. The effect of Sparkling Aria is prevented if the holder is the only target. Secondary effects added by King's Rock, Razor Fang, and the Poison Touch, Stench, and Toxic Chain Abilities are also prevented against the holder.",shortDesc:"Holder is not affected by the secondary effect of another Pokemon's attack."},
crabominite:{name:"Crabominite",spritenum:0,megaStone:{Crabominable:"Crabominable-Mega"},itemUser:["Crabominable"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2644,gen:9},
crackedpot:{name:"Cracked Pot",spritenum:719,fling:{basePower:80},num:1253,gen:8,shortDesc:"Evolves Sinistea into Polteageist when used.",desc:"Evolves Sinistea into Polteageist when used."},
custapberry:{name:"Custap Berry",spritenum:86,isBerry:true,naturalGift:{basePower:100,type:"Ghost"},onFractionalPriorityPriority:-2,num:210,gen:4,shortDesc:"Holder moves first in its priority bracket when at 1/4 max HP or less. Single use.",desc:"Holder moves first in its priority bracket when at 1/4 max HP or less. Single use."},
damprock:{name:"Damp Rock",spritenum:88,fling:{basePower:60},num:285,gen:4,shortDesc:"Holder's use of Rain Dance lasts 8 turns instead of 5.",desc:"Holder's use of Rain Dance lasts 8 turns instead of 5."},
darkgem:{name:"Dark Gem",spritenum:89,isGem:true,num:562,gen:5,shortDesc:"Holder's first successful Dark-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Dark-type attack will have 1.3x power. Single use."},
darkiniumz:{name:"Darkinium Z",spritenum:646,onPlate:"Dark",onTakeItem:false,zMove:true,zMoveType:"Dark",forcedForme:"Arceus-Dark",num:791,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Dark move, this item allows it to use a Dark Z-Move.",desc:"If holder has a Dark move, this item allows it to use a Dark Z-Move."},
darkmemory:{name:"Dark Memory",spritenum:683,onMemory:"Dark",forcedForme:"Silvally-Dark",itemUser:["Silvally-Dark"],num:919,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Dark type.",desc:"Holder's Multi-Attack is Dark type."},
darkranite:{name:"Darkranite",spritenum:0,megaStone:{Darkrai:"Darkrai-Mega"},itemUser:["Darkrai"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2568,gen:9},
dawnstone:{name:"Dawn Stone",spritenum:92,fling:{basePower:80},num:109,gen:4,desc:"Evolves male Kirlia into Gallade and female Snorunt into Froslass when used.",shortDesc:"Evolves certain species of Pokemon when used."},
decidiumz:{name:"Decidium Z",spritenum:650,onTakeItem:false,zMove:"Sinister Arrow Raid",zMoveFrom:"Spirit Shackle",itemUser:["Decidueye"],num:798,gen:7,isNonstandard:"Past",shortDesc:"If held by a Decidueye with Spirit Shackle, it can use Sinister Arrow Raid.",desc:"If held by a Decidueye with Spirit Shackle, it can use Sinister Arrow Raid."},
deepseascale:{name:"Deep Sea Scale",spritenum:93,fling:{basePower:30},onModifySpDPriority:2,itemUser:["Clamperl"],num:227,gen:3,isNonstandard:"Past",desc:"If held by a Clamperl, its Sp. Def is doubled. Evolves Clamperl into Gorebyss when traded.",shortDesc:"If held by a Clamperl, its Sp. Def is doubled."},
deepseatooth:{name:"Deep Sea Tooth",spritenum:94,fling:{basePower:90},onModifySpAPriority:1,itemUser:["Clamperl"],num:226,gen:3,isNonstandard:"Past",desc:"If held by a Clamperl, its Sp. Atk is doubled. Evolves Clamperl into Huntail when traded.",shortDesc:"If held by a Clamperl, its Sp. Atk is doubled."},
deltaazumarilliumz:{name:"Delta Azumarillium Z",spritenum:636,onTakeItem:false,zMove:"Glacial Pinion",zMoveFrom:"Icicle Flail",itemUser:["Azumarill-Delta"],num:-42,shortDesc:"If Held by Azumarill-Delta with Icicle Flail, it can use Glacial Pinion.",desc:"If Held by Azumarill-Delta with Icicle Flail, it can use Glacial Pinion."},
deltacharizardite:{name:"Delta Charizardite",spritenum:8,megaStone:{"Charizard-Delta":"Charizard-Delta-Mega"},itemUser:["Charizard-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-19,shortDesc:"If held by a Delta-Charizard, this item allows it to Mega Evolve in battle.",desc:"If held by a Delta-Charizard, this item allows it to Mega Evolve in battle."},
deltachimechite:{name:"Delta Chimechite",spritenum:30,megaStone:{"Chimecho-Delta":"Chimecho-Delta-Mega"},itemUser:["Chimecho-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-28,shortDesc:"If held by a Delta-Chimecho, this item allows it to Mega Evolve in battle.",desc:"If held by a Delta-Chimecho, this item allows it to Mega Evolve in battle."},
deltagholdiumz:{name:"Delta Gholdium Z",spritenum:633,onTakeItem:false,zMove:"Ride The Wave",zMoveFrom:"Pearly Parade",itemUser:["Gholdengo-Delta"],num:-5,shortDesc:"If held by Gholdengo-Delta with Pearly Parade, allows it to use Ride The Wave.",desc:"If held by Gholdengo-Delta with Pearly Parade, allows it to use Ride The Wave."},
deltahaxorusite:{name:"Delta Haxorusite",spritenum:1,megaStone:{"Haxorus-Delta":"Haxorus-Delta-Mega"},itemUser:["Haxorus-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-12,shortDesc:"If held by Haxorus-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Haxorus-Delta, this item allows it to Mega Evolve in battle."},
deltainfernapeite:{name:"Delta Infernapeite",spritenum:11,megaStone:{"Infernape-Delta":"Infernape-Delta-Mega"},itemUser:["Infernape-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-8,shortDesc:"If held by Infernape-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Infernape-Delta, this item allows it to Mega Evolve in battle."},
deltakeldeonite:{name:"Delta Keldeonite",spritenum:0,megaStone:{"Keldeo-Delta":"Keldeo-Delta-Mega"},itemUser:["Keldeo-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-32,shortDesc:"If held by Keldeo-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Keldeo-Delta, this item allows it to Mega Evolve in battle."},
deltaklinklangiumz:{name:"Delta Klinklangium Z",spritenum:636,onTakeItem:false,zMove:"Absolute Zero",zMoveFrom:"Flux Emission",itemUser:["Klinklang-Delta"],num:-15,shortDesc:"If held by Klinklang-Delta with Flux Emission, allows it to use Absolute Zero.",desc:"If held by Klinklang-Delta with Flux Emission, allows it to use Absolute Zero."},
deltakricketite:{name:"Delta Kricketite",spritenum:576,megaStone:{"Kricketune-Delta":"Kricketune-Delta-Mega"},itemUser:["Kricketune-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },gen:9,num:-52,shortDesc:"If held by Kricketune-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Kricketune-Delta, this item allows it to Mega Evolve in battle."},
deltalatiasite:{name:"Delta Latiasite",spritenum:629,megaStone:{"Latias-Delta":"Latias-Delta-Mega"},itemUser:["Latias-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-1,gen:9,shortDesc:"If held by Latias-Delta, this item allows her to Mega Evolve in battle.",desc:"If held by Latias-Delta, this item allows her to Mega Evolve in battle."},
deltalatiosite:{name:"Delta Latiosite",spritenum:630,megaStone:{"Latios-Delta":"Latios-Delta-Mega"},itemUser:["Latios-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-2,gen:9,shortDesc:"If held by Latios-Delta, this item allows him to Mega Evolve in battle.",desc:"If held by Latios-Delta, this item allows him to Mega Evolve in battle."},
deltalopunnite:{name:"Delta Lopunnite",spritenum:9,megaStone:{"Lopunny-Delta":"Lopunny-Delta-Mega"},itemUser:["Lopunny-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-7,shortDesc:"If held by Lopunny-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Lopunny-Delta, this item allows it to Mega Evolve in battle."},
deltamawilite:{name:"Delta Mawilite",spritenum:8,megaStone:{"Mawile-Delta":"Mawile-Delta-Mega"},itemUser:["Mawile-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-51,shortDesc:"If held by Mawile-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Mawile-Delta, this item allows it to Mega Evolve in battle."},
deltametagrossite:{name:"Delta Metagrossite",spritenum:33,megaStone:{"Metagross-Delta":"Metagross-Delta-Mega"},itemUser:["Metagross-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-29,shortDesc:"If held by Metagross-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Metagross-Delta, this item allows it to Mega Evolve in battle."},
deltasteelixite:{name:"Delta Steelixite",spritenum:14,megaStone:{"Steelix-Delta":"Steelix-Delta-Mega"},itemUser:["Steelix-Delta"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-3,shortDesc:"If held by Steelix-Delta, this item allows it to Mega Evolve in battle.",desc:"If held by Steelix-Delta, this item allows it to Mega Evolve in battle."},
deltatyphlosiumz:{name:"Delta Typhlosium Z",spritenum:634,onTakeItem:false,zMove:"Cataclysmic Typhoon",zMoveFrom:"Thunder",itemUser:["Typhlosion-Delta"],num:-4,shortDesc:"If held by a Typhlosion-Delta with Thunder, allows it to use Cataclysmic Typhoon",desc:"If held by a Typhlosion-Delta with Thunder, allows it to use Cataclysmic Typhoon"},
deltavictiniumz:{name:"Delta Victinium Z",spritenum:634,onTakeItem:false,zMove:"Vow to Win",zMoveFrom:"V-Ascend",itemUser:["Victini-Delta"],num:-47,shortDesc:"If Held by Victini-Delta with V-Ascend, it can use Vow To Win.",desc:"If Held by Victini-Delta with V-Ascend, it can use Vow To Win."},
deltazeraoriumz:{name:"Delta Zeraorium Z",spritenum:632,onTakeItem:false,zMove:"Crimson Fist Blitz",zMoveFrom:"Flashpoint Fists",itemUser:["Zeraora-Delta"],num:-46,shortDesc:"If Held by Zeraora-Delta with Flashpoint Fists, it can use Crimson Fist Blitz.",desc:"If Held by Zeraora-Delta with Flashpoint Fists, it can use Crimson Fist Blitz."},
delphoxite:{name:"Delphoxite",spritenum:20,megaStone:{Delphox:"Delphox-Mega"},itemUser:["Delphox"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2576,gen:9,shortDesc:"If held by a Delphox, this item allows it to Mega Evolve in battle.",desc:"If held by a Delphox, this item allows it to Mega Evolve in battle."},
destinyknot:{name:"Destiny Knot",spritenum:95,fling:{basePower:10},onAttractPriority:-100,num:280,gen:4,shortDesc:"If holder becomes infatuated, the other Pokemon also becomes infatuated.",desc:"If holder becomes infatuated, the other Pokemon also becomes infatuated."},
diancite:{name:"Diancite",spritenum:624,megaStone:{Diancie:"Diancie-Mega"},itemUser:["Diancie"],num:764,gen:6,isNonstandard:"Past",shortDesc:"If held by a Diancie, this item allows it to Mega Evolve in battle.",desc:"If held by a Diancie, this item allows it to Mega Evolve in battle."},
diveball:{name:"Dive Ball",spritenum:101,num:7,gen:3,isPokeball:true,shortDesc:"A Poke Ball that works especially well on Pokemon that live underwater.",desc:"A Poke Ball that works especially well on Pokemon that live underwater."},
domefossil:{name:"Dome Fossil",spritenum:102,fling:{basePower:100},num:102,gen:3,isNonstandard:"Past",shortDesc:"Can be revived into Kabuto.",desc:"Can be revived into Kabuto."},
dousedrive:{name:"Douse Drive",spritenum:103,onDrive:"Water",forcedForme:"Genesect-Douse",itemUser:["Genesect-Douse"],num:116,gen:5,isNonstandard:"Past",shortDesc:"Holder's Techno Blast is Water type.",desc:"Holder's Techno Blast is Water type."},
dracoplate:{name:"Draco Plate",spritenum:105,onPlate:"Dragon",onBasePowerPriority:15,forcedForme:"Arceus-Dragon",num:311,gen:4,shortDesc:"Holder's Dragon-type attacks have 1.2x power. Judgment is Dragon type.",desc:"Holder's Dragon-type attacks have 1.2x power. Judgment is Dragon type."},
dragalgite:{name:"Dragalgite",spritenum:565,megaStone:{Dragalge:"Dragalge-Mega"},itemUser:["Dragalge"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2582,gen:9,shortDesc:"If held by a Dragalge, this item allows it to Mega Evolve in battle.",desc:"If held by a Dragalge, this item allows it to Mega Evolve in battle."},
dragetsunite:{name:"Dragetsunite",spritenum:547,megaStone:{Dragetsu:"Dragetsu-Mega"},itemUser:["Dragetsu"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:-56,gen:9,shortDesc:"If held by a Dragetsu, this item allows it to Mega Evolve in battle.",desc:"If held by a Dragetsu, this item allows it to Mega Evolve in battle."},
dragonfang:{name:"Dragon Fang",spritenum:106,fling:{basePower:70},onBasePowerPriority:15,num:250,gen:2,shortDesc:"Holder's Dragon-type attacks have 1.2x power.",desc:"Holder's Dragon-type attacks have 1.2x power."},
dragongem:{name:"Dragon Gem",spritenum:107,isGem:true,num:561,gen:5,shortDesc:"Holder's first successful Dragon-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Dragon-type attack will have 1.3x power. Single use."},
dragoninite:{name:"Dragoninite",spritenum:547,megaStone:{Dragonite:"Dragonite-Mega"},itemUser:["Dragonite"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2562,gen:9,shortDesc:"If held by a Dragonite, this item allows it to Mega Evolve in battle.",desc:"If held by a Dragonite, this item allows it to Mega Evolve in battle."},
dragoniumz:{name:"Dragonium Z",spritenum:645,onPlate:"Dragon",onTakeItem:false,zMove:true,zMoveType:"Dragon",forcedForme:"Arceus-Dragon",num:790,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Dragon move, this item allows it to use a Dragon Z-Move.",desc:"If holder has a Dragon move, this item allows it to use a Dragon Z-Move."},
dragonmemory:{name:"Dragon Memory",spritenum:682,onMemory:"Dragon",forcedForme:"Silvally-Dragon",itemUser:["Silvally-Dragon"],num:918,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Dragon type.",desc:"Holder's Multi-Attack is Dragon type."},
dragonscale:{name:"Dragon Scale",spritenum:108,fling:{basePower:30},num:235,gen:2,shortDesc:"Evolves Seadra into Kingdra when traded.",desc:"Evolves Seadra into Kingdra when traded."},
dreaddrive:{name:"Dread Drive",spritenum:110,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2047) ||
                pokemon.baseSpecies.num === 2047) {
                return false;
            }
            return true;
        },onUpdate(pokemon) {
            if ((pokemon.driveused === true)) {
                return;
            }
            else {
                if (pokemon.species.name === "Iron Pilot-Dread" &&
                    pokemon.hasAbility("quarkdrive") &&
                    !this.field.isTerrain("electricterrain")) {
                    pokemon.addVolatile("quarkdrive");
                    pokemon.driveused = true;
                }
            }
        },onDrive:"Dark",forcedForme:"Iron Pilot-Dread",itemUser:["Iron Pilot-Dread"],num:-14,shortDesc:"Holder's Techno Beam is Dark type.",desc:"Holder's Techno Beam is Dark type."},
drampanite:{name:"Drampanite",spritenum:569,megaStone:{Drampa:"Drampa-Mega"},itemUser:["Drampa"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2585,gen:9,shortDesc:"If held by a Drampa, this item allows it to Mega Evolve in battle.",desc:"If held by a Drampa, this item allows it to Mega Evolve in battle."},
dreadplate:{name:"Dread Plate",spritenum:110,onPlate:"Dark",onBasePowerPriority:15,forcedForme:"Arceus-Dark",num:312,gen:4,shortDesc:"Holder's Dark-type attacks have 1.2x power. Judgment is Dark type.",desc:"Holder's Dark-type attacks have 1.2x power. Judgment is Dark type."},
dreamball:{name:"Dream Ball",spritenum:111,num:576,gen:5,isPokeball:true,shortDesc:"A Poke Ball that makes it easier to catch wild Pokémon while they're asleep.",desc:"A Poke Ball that makes it easier to catch wild Pokémon while they're asleep."},
drifblimpiumz:{name:"Drifblimpium Z",spritenum:644,onTakeItem:false,zMove:"One-Way Journey",zMoveFrom:"Phantasmal Voyage",itemUser:["Drifblimp"],num:-43,shortDesc:"If Held by Drifblim with Phantasmal Voyage, it can use One-Way Journey.",desc:"If Held by Drifblim with Phantasmal Voyage, it can use One-Way Journey."},
dubiousdisc:{name:"Dubious Disc",spritenum:113,fling:{basePower:50},num:324,gen:4,shortDesc:"Evolves Porygon2 into Porygon-Z when traded.",desc:"Evolves Porygon2 into Porygon-Z when traded."},
durinberry:{name:"Durin Berry",spritenum:114,isBerry:true,naturalGift:{basePower:100,type:"Water"},onEat:false,num:182,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
duskball:{name:"Dusk Ball",spritenum:115,num:13,gen:4,isPokeball:true,shortDesc:"A Poke Ball that makes it easier to catch wild Pokemon at night or in caves.",desc:"A Poke Ball that makes it easier to catch wild Pokemon at night or in caves."},
duskstone:{name:"Dusk Stone",spritenum:116,fling:{basePower:80},num:108,gen:4,desc:"Evolves Murkrow into Honchkrow, Misdreavus into Mismagius, Lampent into Chandelure, and Doublade into Aegislash when used.",shortDesc:"Evolves certain species of Pokemon when used."},
earthplate:{name:"Earth Plate",spritenum:117,onPlate:"Ground",onBasePowerPriority:15,forcedForme:"Arceus-Ground",num:305,gen:4,shortDesc:"Holder's Ground-type attacks have 1.2x power. Judgment is Ground type.",desc:"Holder's Ground-type attacks have 1.2x power. Judgment is Ground type."},
eelektrossite:{name:"Eelektrossite",spritenum:556,megaStone:{Eelektross:"Eelektross-Mega"},itemUser:["Eelektross"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2573,gen:9,shortDesc:"If held by an Eelektross, this item allows it to Mega Evolve in battle.",desc:"If held by an Eelektross, this item allows it to Mega Evolve in battle."},
eeviumz:{name:"Eevium Z",spritenum:657,onTakeItem:false,zMove:"Extreme Evoboost",zMoveFrom:"Last Resort",itemUser:["Eevee"],num:805,gen:7,isNonstandard:"Past",shortDesc:"If held by an Eevee with Last Resort, it can use Extreme Evoboost.",desc:"If held by an Eevee with Last Resort, it can use Extreme Evoboost."},
ejectbutton:{name:"Eject Button",spritenum:118,fling:{basePower:30},onAfterMoveSecondaryPriority:2,num:547,gen:5,shortDesc:"If holder survives a hit, it immediately switches out to a chosen ally. Single use.",desc:"If holder survives a hit, it immediately switches out to a chosen ally. Single use."},
ejectpack:{name:"Eject Pack",spritenum:714,fling:{basePower:50},onAnySwitchInPriority:-4,onResidualOrder:29,num:1119,gen:8,shortDesc:"If the holder's stat stages are lowered, it switches to a chosen ally. Single use.",desc:"If the holder's stat stages are lowered, it switches to a chosen ally. Single use."},
electirizer:{name:"Electirizer",spritenum:119,fling:{basePower:80},num:322,gen:4,shortDesc:"Evolves Electabuzz into Electivire when traded.",desc:"Evolves Electabuzz into Electivire when traded."},
electricgem:{name:"Electric Gem",spritenum:120,isGem:true,num:550,gen:5,shortDesc:"Holder's first successful Electric-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Electric-type attack will have 1.3x power. Single use."},
electricmemory:{name:"Electric Memory",spritenum:679,onMemory:"Electric",forcedForme:"Silvally-Electric",itemUser:["Silvally-Electric"],num:915,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Electric type.",desc:"Holder's Multi-Attack is Electric type."},
electricseed:{name:"Electric Seed",spritenum:664,fling:{basePower:10},onSwitchInPriority:-1,boosts:{def:1},num:881,gen:7,shortDesc:"If the terrain is Electric Terrain, raises holder's Defense by 1 stage. Single use.",desc:"If the terrain is Electric Terrain, raises holder's Defense by 1 stage. Single use."},
electriumz:{name:"Electrium Z",spritenum:634,onPlate:"Electric",onTakeItem:false,zMove:true,zMoveType:"Electric",forcedForme:"Arceus-Electric",num:779,gen:7,isNonstandard:"Past",shortDesc:"If holder has an Electric move, this item allows it to use an Electric Z-Move.",desc:"If holder has an Electric move, this item allows it to use an Electric Z-Move."},
emboarite:{name:"Emboarite",spritenum:552,megaStone:{Emboar:"Emboar-Mega"},itemUser:["Emboar"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2569,gen:9,shortDesc:"If held by an Emboar, this item allows it to Mega Evolve in battle.",desc:"If held by an Emboar, this item allows it to Mega Evolve in battle."},
enigmaberry:{name:"Enigma Berry",spritenum:124,isBerry:true,naturalGift:{basePower:100,type:"Bug"},num:208,gen:3,shortDesc:"Restores 1/4 max HP after holder is hit by a supereffective move. Single use.",desc:"Restores 1/4 max HP after holder is hit by a supereffective move. Single use."},
eviolite:{name:"Eviolite",spritenum:130,fling:{basePower:40},onModifyDefPriority:2,onModifySpDPriority:2,num:538,gen:5,shortDesc:"If holder's species can evolve, its Defense and Sp. Def are 1.5x.",desc:"If holder's species can evolve, its Defense and Sp. Def are 1.5x."},
excadrite:{name:"Excadrite",spritenum:553,megaStone:{Excadrill:"Excadrill-Mega"},itemUser:["Excadrill"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2570,gen:9,shortDesc:"If held by an Excadrill, this item allows it to Mega Evolve in battle.",desc:"If held by an Excadrill, this item allows it to Mega Evolve in battle."},
expertbelt:{name:"Expert Belt",spritenum:132,fling:{basePower:10},num:268,gen:4,shortDesc:"Holder's attacks that are super effective against the target do 1.2x damage.",desc:"Holder's attacks that are super effective against the target do 1.2x damage."},
fairiumz:{name:"Fairium Z",spritenum:648,onPlate:"Fairy",onTakeItem:false,zMove:true,zMoveType:"Fairy",forcedForme:"Arceus-Fairy",num:793,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Fairy move, this item allows it to use a Fairy Z-Move.",desc:"If holder has a Fairy move, this item allows it to use a Fairy Z-Move."},
fairyfeather:{name:"Fairy Feather",spritenum:754,fling:{basePower:10},onBasePowerPriority:15,num:2401,gen:9,shortDesc:"Holder's Fairy-type attacks have 1.2x power.",desc:"Holder's Fairy-type attacks have 1.2x power."},
fairygem:{name:"Fairy Gem",spritenum:611,isGem:true,num:715,gen:6,shortDesc:"Holder's first successful Fairy-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Fairy-type attack will have 1.3x power. Single use."},
fairymemory:{name:"Fairy Memory",spritenum:684,onMemory:"Fairy",forcedForme:"Silvally-Fairy",itemUser:["Silvally-Fairy"],num:920,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Fairy type.",desc:"Holder's Multi-Attack is Fairy type."},
falinksite:{name:"Falinksite",spritenum:570,megaStone:{Falinks:"Falinks-Mega"},itemUser:["Falinks"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2587,gen:9,shortDesc:"If held by a Falinks, this item allows it to Mega Evolve in battle.",desc:"If held by a Falinks, this item allows it to Mega Evolve in battle."},
fastball:{name:"Fast Ball",spritenum:137,num:492,gen:2,isPokeball:true,shortDesc:"A Poke Ball that makes it easier to catch Pokemon which are quick to run away.",desc:"A Poke Ball that makes it easier to catch Pokemon which are quick to run away."},
feraligite:{name:"Feraligite",spritenum:549,megaStone:{Feraligatr:"Feraligatr-Mega"},itemUser:["Feraligatr"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2564,gen:9,shortDesc:"If held by a Feraligatr, this item allows it to Mega Evolve in battle.",desc:"If held by a Feraligatr, this item allows it to Mega Evolve in battle."},
fightinggem:{name:"Fighting Gem",spritenum:139,isGem:true,num:553,gen:5,shortDesc:"Holder's first successful Fighting-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Fighting-type attack will have 1.3x power. Single use."},
fightingmemory:{name:"Fighting Memory",spritenum:668,onMemory:"Fighting",forcedForme:"Silvally-Fighting",itemUser:["Silvally-Fighting"],num:904,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Fighting type.",desc:"Holder's Multi-Attack is Fighting type."},
fightiniumz:{name:"Fightinium Z",spritenum:637,onPlate:"Fighting",onTakeItem:false,zMove:true,zMoveType:"Fighting",forcedForme:"Arceus-Fighting",num:782,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Fighting move, this item allows it to use a Fighting Z-Move.",desc:"If holder has a Fighting move, this item allows it to use a Fighting Z-Move."},
figyberry:{name:"Figy Berry",spritenum:140,isBerry:true,naturalGift:{basePower:80,type:"Bug"},num:159,gen:3,shortDesc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -Atk Nature. Single use.",desc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -Atk Nature. Single use."},
firegem:{name:"Fire Gem",spritenum:141,isGem:true,num:548,gen:5,shortDesc:"Holder's first successful Fire-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Fire-type attack will have 1.3x power. Single use."},
firememory:{name:"Fire Memory",spritenum:676,onMemory:"Fire",forcedForme:"Silvally-Fire",itemUser:["Silvally-Fire"],num:912,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Fire type.",desc:"Holder's Multi-Attack is Fire type."},
firestone:{name:"Fire Stone",spritenum:142,fling:{basePower:30},num:82,gen:1,desc:"Evolves Vulpix into Ninetales, Growlithe into Arcanine, Eevee into Flareon, and Pansear into Simisear when used.",shortDesc:"Evolves certain species of Pokemon when used."},
firiumz:{name:"Firium Z",spritenum:632,onPlate:"Fire",onTakeItem:false,zMove:true,zMoveType:"Fire",forcedForme:"Arceus-Fire",num:777,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Fire move, this item allows it to use a Fire Z-Move.",desc:"If holder has a Fire move, this item allows it to use a Fire Z-Move."},
fistplate:{name:"Fist Plate",spritenum:143,onPlate:"Fighting",onBasePowerPriority:15,forcedForme:"Arceus-Fighting",num:303,gen:4,shortDesc:"Holder's Fighting-type attacks have 1.2x power. Judgment is Fighting type.",desc:"Holder's Fighting-type attacks have 1.2x power. Judgment is Fighting type."},
flameorb:{name:"Flame Orb",spritenum:145,fling:{basePower:30,status:"brn"},onResidualOrder:28,onResidualSubOrder:3,num:273,gen:4,shortDesc:"At the end of every turn, this item attempts to burn the holder.",desc:"At the end of every turn, this item attempts to burn the holder."},
flameplate:{name:"Flame Plate",spritenum:146,onPlate:"Fire",onBasePowerPriority:15,forcedForme:"Arceus-Fire",num:298,gen:4,shortDesc:"Holder's Fire-type attacks have 1.2x power. Judgment is Fire type.",desc:"Holder's Fire-type attacks have 1.2x power. Judgment is Fire type."},
floatstone:{name:"Float Stone",spritenum:147,fling:{basePower:30},num:539,gen:5,shortDesc:"Holder's weight is halved.",desc:"Holder's weight is halved."},
floettite:{name:"Floettite",spritenum:562,megaStone:{"Floette-Eternal":"Floette-Mega"},itemUser:["Floette-Eternal"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:2579,gen:9,shortDesc:"If held by an Eternal Flower Floette, this item allows it to Mega Evolve in battle.",desc:"If held by an Eternal Flower Floette, this item allows it to Mega Evolve in battle."},
flowersweet:{name:"Flower Sweet",spritenum:708,fling:{basePower:0},num:1113,gen:8,shortDesc:"Evolves Milcery into Alcremie when held and spun around.",desc:"Evolves Milcery into Alcremie when held and spun around."},
flygonite:{name:"Flygonite",spritenum:3,megaStone:{Flygon:"Flygon-Mega"},itemUser:["Flygon"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:-9,shortDesc:"If held by a Flygon, this item allows it to Mega Evolve in battle.",desc:"If held by a Flygon, this item allows it to Mega Evolve in battle."},
flyinggem:{name:"Flying Gem",spritenum:149,isGem:true,num:556,gen:5,shortDesc:"Holder's first successful Flying-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Flying-type attack will have 1.3x power. Single use."},
flyingmemory:{name:"Flying Memory",spritenum:669,onMemory:"Flying",forcedForme:"Silvally-Flying",itemUser:["Silvally-Flying"],num:905,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Flying type.",desc:"Holder's Multi-Attack is Flying type."},
flyiniumz:{name:"Flyinium Z",spritenum:640,onPlate:"Flying",onTakeItem:false,zMove:true,zMoveType:"Flying",forcedForme:"Arceus-Flying",num:785,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Flying move, this item allows it to use a Flying Z-Move.",desc:"If holder has a Flying move, this item allows it to use a Flying Z-Move."},
focusband:{name:"Focus Band",spritenum:150,fling:{basePower:10},onDamagePriority:-40,num:230,gen:2,shortDesc:"Holder has a 10% chance to survive an attack that would KO it with 1 HP.",desc:"Holder has a 10% chance to survive an attack that would KO it with 1 HP."},
focussash:{name:"Focus Sash",spritenum:151,fling:{basePower:10},onDamagePriority:-40,num:275,gen:4,shortDesc:"If holder's HP is full, will survive an attack that would KO it with 1 HP. Single use.",desc:"If holder's HP is full, will survive an attack that would KO it with 1 HP. Single use."},
fossilizedbird:{name:"Fossilized Bird",spritenum:700,fling:{basePower:100},num:1105,gen:8,isNonstandard:"Past",shortDesc:"Can revive into Dracozolt with Fossilized Drake or Arctozolt with Fossilized Dino.",desc:"Can revive into Dracozolt with Fossilized Drake or Arctozolt with Fossilized Dino."},
fossilizeddino:{name:"Fossilized Dino",spritenum:703,fling:{basePower:100},num:1108,gen:8,isNonstandard:"Past",shortDesc:"Can revive into Arctovish with Fossilized Fish or Arctozolt with Fossilized Bird.",desc:"Can revive into Arctovish with Fossilized Fish or Arctozolt with Fossilized Bird."},
fossilizeddrake:{name:"Fossilized Drake",spritenum:702,fling:{basePower:100},num:1107,gen:8,isNonstandard:"Past",shortDesc:"Can revive into Dracozolt with Fossilized Bird or Dracovish with Fossilized Fish.",desc:"Can revive into Dracozolt with Fossilized Bird or Dracovish with Fossilized Fish."},
fossilizedfish:{name:"Fossilized Fish",spritenum:701,fling:{basePower:100},num:1106,gen:8,isNonstandard:"Past",shortDesc:"Can revive into Dracovish with Fossilized Drake or Arctovish with Fossilized Dino.",desc:"Can revive into Dracovish with Fossilized Drake or Arctovish with Fossilized Dino."},
friendball:{name:"Friend Ball",spritenum:153,num:497,gen:2,isPokeball:true,shortDesc:"A Poke Ball that makes caught Pokemon more friendly.",desc:"A Poke Ball that makes caught Pokemon more friendly."},
froslassite:{name:"Froslassite",spritenum:551,megaStone:{Froslass:"Froslass-Mega"},itemUser:["Froslass"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2566,gen:9,shortDesc:"If held by a Froslass, this item allows it to Mega Evolve in battle.",desc:"If held by a Froslass, this item allows it to Mega Evolve in battle."},
fullincense:{name:"Full Incense",spritenum:155,fling:{basePower:10},onFractionalPriority:-0.1,num:316,gen:4,isNonstandard:"Past",shortDesc:"Holder moves last in its priority bracket.",desc:"Holder moves last in its priority bracket."},
galaricacuff:{name:"Galarica Cuff",spritenum:739,fling:{basePower:30},num:1582,gen:8,shortDesc:"Evolves Galarian Slowpoke into Galarian Slowbro when used.",desc:"Evolves Galarian Slowpoke into Galarian Slowbro when used."},
galaricawreath:{name:"Galarica Wreath",spritenum:740,fling:{basePower:30},num:1592,gen:8,shortDesc:"Evolves Galarian Slowpoke into Galarian Slowking when used.",desc:"Evolves Galarian Slowpoke into Galarian Slowking when used."},
galladite:{name:"Galladite",spritenum:616,megaStone:{Gallade:"Gallade-Mega"},itemUser:["Gallade"],num:756,gen:6,isNonstandard:"Past",shortDesc:"If held by a Gallade, this item allows it to Mega Evolve in battle.",desc:"If held by a Gallade, this item allows it to Mega Evolve in battle."},
ganlonberry:{name:"Ganlon Berry",spritenum:158,isBerry:true,naturalGift:{basePower:100,type:"Ice"},num:202,gen:3,shortDesc:"Raises holder's Defense by 1 stage when at 1/4 max HP or less. Single use.",desc:"Raises holder's Defense by 1 stage when at 1/4 max HP or less. Single use."},
garchompite:{name:"Garchompite",spritenum:573,megaStone:{Garchomp:"Garchomp-Mega"},itemUser:["Garchomp"],num:683,gen:6,isNonstandard:"Past",shortDesc:"If held by a Garchomp, this item allows it to Mega Evolve in battle.",desc:"If held by a Garchomp, this item allows it to Mega Evolve in battle."},
garchompitez:{name:"Garchompite Z",spritenum:573,megaStone:{Garchomp:"Garchomp-Mega-Z"},itemUser:["Garchomp"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2640,gen:9},
gardevoirite:{name:"Gardevoirite",spritenum:587,megaStone:{Gardevoir:"Gardevoir-Mega"},itemUser:["Gardevoir"],num:657,gen:6,isNonstandard:"Past",shortDesc:"If held by a Gardevoir, this item allows it to Mega Evolve in battle.",desc:"If held by a Gardevoir, this item allows it to Mega Evolve in battle."},
gengarite:{name:"Gengarite",spritenum:588,megaStone:{Gengar:"Gengar-Mega"},itemUser:["Gengar"],num:656,gen:6,isNonstandard:"Past",shortDesc:"If held by a Gengar, this item allows it to Mega Evolve in battle.",desc:"If held by a Gengar, this item allows it to Mega Evolve in battle."},
ghostgem:{name:"Ghost Gem",spritenum:161,isGem:true,num:560,gen:5,shortDesc:"Holder's first successful Ghost-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Ghost-type attack will have 1.3x power. Single use."},
ghostiumz:{name:"Ghostium Z",spritenum:644,onPlate:"Ghost",onTakeItem:false,zMove:true,zMoveType:"Ghost",forcedForme:"Arceus-Ghost",num:789,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Ghost move, this item allows it to use a Ghost Z-Move.",desc:"If holder has a Ghost move, this item allows it to use a Ghost Z-Move."},
ghostmemory:{name:"Ghost Memory",spritenum:674,onMemory:"Ghost",forcedForme:"Silvally-Ghost",itemUser:["Silvally-Ghost"],num:910,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Ghost type.",desc:"Holder's Multi-Attack is Ghost type."},
glalitite:{name:"Glalitite",spritenum:623,megaStone:{Glalie:"Glalie-Mega"},itemUser:["Glalie"],num:763,gen:6,isNonstandard:"Past",shortDesc:"If held by a Glalie, this item allows it to Mega Evolve in battle.",desc:"If held by a Glalie, this item allows it to Mega Evolve in battle."},
glimmoranite:{name:"Glimmoranite",spritenum:0,megaStone:{Glimmora:"Glimmora-Mega"},itemUser:["Glimmora"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2650,gen:9},
goldbottlecap:{name:"Gold Bottle Cap",spritenum:697,fling:{basePower:30},num:796,gen:7,shortDesc:"Used for Hyper Training. All of a Pokemon's stats are calculated with an IV of 31.",desc:"Used for Hyper Training. All of a Pokemon's stats are calculated with an IV of 31."},
golisopite:{name:"Golisopite",spritenum:0,megaStone:{Golisopod:"Golisopod-Mega"},itemUser:["Golisopod"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2645,gen:9},
golurkite:{name:"Golurkite",spritenum:0,megaStone:{Golurk:"Golurk-Mega"},itemUser:["Golurk"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2642,gen:9},
grassgem:{name:"Grass Gem",spritenum:172,isGem:true,num:551,gen:5,shortDesc:"Holder's first successful Grass-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Grass-type attack will have 1.3x power. Single use."},
grassiumz:{name:"Grassium Z",spritenum:635,onPlate:"Grass",onTakeItem:false,zMove:true,zMoveType:"Grass",forcedForme:"Arceus-Grass",num:780,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Grass move, this item allows it to use a Grass Z-Move.",desc:"If holder has a Grass move, this item allows it to use a Grass Z-Move."},
grassmemory:{name:"Grass Memory",spritenum:678,onMemory:"Grass",forcedForme:"Silvally-Grass",itemUser:["Silvally-Grass"],num:914,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Grass type.",desc:"Holder's Multi-Attack is Grass type."},
grassyseed:{name:"Grassy Seed",spritenum:667,fling:{basePower:10},onSwitchInPriority:-1,boosts:{def:1},num:884,gen:7,shortDesc:"If the terrain is Grassy Terrain, raises holder's Defense by 1 stage. Single use.",desc:"If the terrain is Grassy Terrain, raises holder's Defense by 1 stage. Single use."},
greatball:{name:"Great Ball",spritenum:174,num:3,gen:1,isPokeball:true,shortDesc:"A high-performance Ball that provides a higher catch rate than a Poke Ball.",desc:"A high-performance Ball that provides a higher catch rate than a Poke Ball."},
greninjite:{name:"Greninjite",spritenum:23,megaStone:{Greninja:"Greninja-Mega"},itemUser:["Greninja"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2577,gen:9,shortDesc:"If held by a Greninja, this item allows it to Mega Evolve in battle.",desc:"If held by a Greninja, this item allows it to Mega Evolve in battle."},
grepaberry:{name:"Grepa Berry",spritenum:178,isBerry:true,naturalGift:{basePower:90,type:"Flying"},onEat:false,num:173,gen:3,shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
gripclaw:{name:"Grip Claw",spritenum:179,fling:{basePower:90},num:286,gen:4,shortDesc:"Holder's partial-trapping moves always last 7 turns.",desc:"Holder's partial-trapping moves always last 7 turns."},
griseouscore:{name:"Griseous Core",spritenum:743,onBasePowerPriority:15,forcedForme:"Giratina-Origin",itemUser:["Giratina-Origin"],num:1779,gen:8,shortDesc:"If held by a Giratina, its Ghost- and Dragon-type attacks have 1.2x power.",desc:"If held by a Giratina, its Ghost- and Dragon-type attacks have 1.2x power."},
griseousorb:{name:"Griseous Orb",spritenum:180,fling:{basePower:60},onBasePowerPriority:15,itemUser:["Giratina"],num:112,gen:4,shortDesc:"If held by a Giratina, its Ghost- and Dragon-type attacks have 1.2x power.",desc:"If held by a Giratina, its Ghost- and Dragon-type attacks have 1.2x power."},
groundgem:{name:"Ground Gem",spritenum:182,isGem:true,num:555,gen:5,shortDesc:"Holder's first successful Ground-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Ground-type attack will have 1.3x power. Single use."},
groundiumz:{name:"Groundium Z",spritenum:639,onPlate:"Ground",onTakeItem:false,zMove:true,zMoveType:"Ground",forcedForme:"Arceus-Ground",num:784,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Ground move, this item allows it to use a Ground Z-Move.",desc:"If holder has a Ground move, this item allows it to use a Ground Z-Move."},
groundmemory:{name:"Ground Memory",spritenum:671,onMemory:"Ground",forcedForme:"Silvally-Ground",itemUser:["Silvally-Ground"],num:907,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Ground type.",desc:"Holder's Multi-Attack is Ground type."},
gyaradosite:{name:"Gyaradosite",spritenum:589,megaStone:{Gyarados:"Gyarados-Mega"},itemUser:["Gyarados"],num:676,gen:6,isNonstandard:"Past",shortDesc:"If held by a Gyarados, this item allows it to Mega Evolve in battle.",desc:"If held by a Gyarados, this item allows it to Mega Evolve in battle."},
habanberry:{name:"Haban Berry",spritenum:185,isBerry:true,naturalGift:{basePower:80,type:"Dragon"},num:197,gen:4,shortDesc:"Halves damage taken from a supereffective Dragon-type attack. Single use.",desc:"Halves damage taken from a supereffective Dragon-type attack. Single use."},
hardstone:{name:"Hard Stone",spritenum:187,fling:{basePower:100},onBasePowerPriority:15,num:238,gen:2,shortDesc:"Holder's Rock-type attacks have 1.2x power.",desc:"Holder's Rock-type attacks have 1.2x power."},
hawluchanite:{name:"Hawluchanite",spritenum:36,megaStone:{Hawlucha:"Hawlucha-Mega"},itemUser:["Hawlucha"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2583,gen:9,shortDesc:"If held by a Hawlucha, this item allows it to Mega Evolve in battle.",desc:"If held by a Hawlucha, this item allows it to Mega Evolve in battle."},
healball:{name:"Heal Ball",spritenum:188,num:14,gen:4,isPokeball:true,shortDesc:"A remedial Poke Ball that restores the caught Pokemon's HP and status problem.",desc:"A remedial Poke Ball that restores the caught Pokemon's HP and status problem."},
hearthflamemask:{name:"Hearthflame Mask",spritenum:760,fling:{basePower:60},onBasePowerPriority:15,forcedForme:"Ogerpon-Hearthflame",itemUser:["Ogerpon-Hearthflame"],num:2408,gen:9,shortDesc:"Ogerpon-Hearthflame: 1.2x power attacks; Terastallize to gain Embody Aspect.",desc:"Ogerpon-Hearthflame: 1.2x power attacks; Terastallize to gain Embody Aspect."},
heatranite:{name:"Heatranite",spritenum:0,megaStone:{Heatran:"Heatran-Mega"},itemUser:["Heatran"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2567,gen:9},
heatrock:{name:"Heat Rock",spritenum:193,fling:{basePower:60},num:284,gen:4,shortDesc:"Holder's use of Sunny Day lasts 8 turns instead of 5.",desc:"Holder's use of Sunny Day lasts 8 turns instead of 5."},
heavyball:{name:"Heavy Ball",spritenum:194,num:495,gen:2,isPokeball:true,shortDesc:"A Poke Ball for catching very heavy Pokemon.",desc:"A Poke Ball for catching very heavy Pokemon."},
heavydutyboots:{name:"Heavy-Duty Boots",spritenum:715,fling:{basePower:80},num:1120,gen:8,shortDesc:"When switching in, the holder is unaffected by hazards on its side of the field.",desc:"When switching in, the holder is unaffected by hazards on its side of the field."},
helixfossil:{name:"Helix Fossil",spritenum:195,fling:{basePower:100},num:101,gen:3,isNonstandard:"Past",shortDesc:"Can be revived into Omanyte.",desc:"Can be revived into Omanyte."},
heracronite:{name:"Heracronite",spritenum:590,megaStone:{Heracross:"Heracross-Mega"},itemUser:["Heracross"],num:680,gen:6,isNonstandard:"Past",shortDesc:"If held by a Heracross, this item allows it to Mega Evolve in battle.",desc:"If held by a Heracross, this item allows it to Mega Evolve in battle."},
hisuianzoroarkanite:{name:"Hisuianzoroarkanite",spritenum:7,megaStone:{"Zoroark-Hisui":"Zoroark-Hisui-Mega"},itemUser:["Zoroark-Hisui"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },shortDesc:"If held by a Zoroark-Hisui, this item allows it to Mega Evolve in battle.",desc:"If held by a Zoroark-Hisui, this item allows it to Mega Evolve in battle."},
hondewberry:{name:"Hondew Berry",spritenum:213,isBerry:true,naturalGift:{basePower:90,type:"Ground"},onEat:false,num:172,gen:3,shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
houndoominite:{name:"Houndoominite",spritenum:591,megaStone:{Houndoom:"Houndoom-Mega"},itemUser:["Houndoom"],num:666,gen:6,isNonstandard:"Past",shortDesc:"If held by a Houndoom, this item allows it to Mega Evolve in battle.",desc:"If held by a Houndoom, this item allows it to Mega Evolve in battle."},
iapapaberry:{name:"Iapapa Berry",spritenum:217,isBerry:true,naturalGift:{basePower:80,type:"Dark"},num:163,gen:3,shortDesc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -Def Nature. Single use.",desc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -Def Nature. Single use."},
icegem:{name:"Ice Gem",spritenum:218,isGem:true,num:552,gen:5,shortDesc:"Holder's first successful Ice-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Ice-type attack will have 1.3x power. Single use."},
icememory:{name:"Ice Memory",spritenum:681,onMemory:"Ice",forcedForme:"Silvally-Ice",itemUser:["Silvally-Ice"],num:917,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Ice type.",desc:"Holder's Multi-Attack is Ice type."},
icestone:{name:"Ice Stone",spritenum:693,fling:{basePower:30},num:849,gen:7,desc:"Evolves Alolan Sandshrew into Alolan Sandslash, Alolan Vulpix into Alolan Ninetales, Eevee into Glaceon, and Galarian Darumaka into Galarian Darmanitan when used.",shortDesc:"Evolves certain species of Pokemon when used."},
icicleplate:{name:"Icicle Plate",spritenum:220,onPlate:"Ice",onBasePowerPriority:15,forcedForme:"Arceus-Ice",num:302,gen:4,shortDesc:"Holder's Ice-type attacks have 1.2x power. Judgment is Ice type.",desc:"Holder's Ice-type attacks have 1.2x power. Judgment is Ice type."},
iciumz:{name:"Icium Z",spritenum:636,onPlate:"Ice",onTakeItem:false,zMove:true,zMoveType:"Ice",forcedForme:"Arceus-Ice",num:781,gen:7,isNonstandard:"Past",shortDesc:"If holder has an Ice move, this item allows it to use an Ice Z-Move.",desc:"If holder has an Ice move, this item allows it to use an Ice Z-Move."},
icyrock:{name:"Icy Rock",spritenum:221,fling:{basePower:40},num:282,gen:4,shortDesc:"Holder's use of Snowscape lasts 8 turns instead of 5.",desc:"Holder's use of Snowscape lasts 8 turns instead of 5."},
illusorysword:{onModifyAtk(pokemon) {
            if (this.field.getPseudoWeather("trickroom")) {
                return this.chainModify([5324, 4096]);
            }
        },onModifyDef(pokemon) {
            if (this.field.getPseudoWeather("trickroom")) {
                return this.chainModify([5324, 4096]);
            }
        },onTakeItem(item, source) {
            if (source.baseSpecies.name === "Magirigus")
                return false;
            return true;
        },name:"Illusory Sword",spritenum:698,itemUser:["Magirigus"],num:-13,shortDesc:"If held by a Magirigus, it gains 1.3x Attack and Defense in Trick Room.",desc:"If held by a Magirigus, it gains 1.3x Attack and Defense in Trick Room."},
inciniumz:{name:"Incinium Z",spritenum:651,onTakeItem:false,zMove:"Malicious Moonsault",zMoveFrom:"Darkest Lariat",itemUser:["Incineroar"],num:799,gen:7,isNonstandard:"Past",shortDesc:"If held by an Incineroar with Darkest Lariat, it can use Malicious Moonsault.",desc:"If held by an Incineroar with Darkest Lariat, it can use Malicious Moonsault."},
insectplate:{name:"Insect Plate",spritenum:223,onPlate:"Bug",onBasePowerPriority:15,forcedForme:"Arceus-Bug",num:308,gen:4,shortDesc:"Holder's Bug-type attacks have 1.2x power. Judgment is Bug type.",desc:"Holder's Bug-type attacks have 1.2x power. Judgment is Bug type."},
ironball:{name:"Iron Ball",spritenum:224,fling:{basePower:130},num:278,gen:4,shortDesc:"Holder is grounded, Speed halved. If Flying type, takes neutral Ground damage.",desc:"Holder is grounded, Speed halved. If Flying type, takes neutral Ground damage."},
ironplate:{name:"Iron Plate",spritenum:225,onPlate:"Steel",onBasePowerPriority:15,forcedForme:"Arceus-Steel",num:313,gen:4,shortDesc:"Holder's Steel-type attacks have 1.2x power. Judgment is Steel type.",desc:"Holder's Steel-type attacks have 1.2x power. Judgment is Steel type."},
jabocaberry:{name:"Jaboca Berry",spritenum:230,isBerry:true,naturalGift:{basePower:100,type:"Dragon"},num:211,gen:4,shortDesc:"If holder is hit by a physical move, attacker loses 1/8 of its max HP. Single use.",desc:"If holder is hit by a physical move, attacker loses 1/8 of its max HP. Single use."},
jawfossil:{name:"Jaw Fossil",spritenum:694,fling:{basePower:100},num:710,gen:6,isNonstandard:"Past",shortDesc:"Can be revived into Tyrunt.",desc:"Can be revived into Tyrunt."},
kangaskhanite:{name:"Kangaskhanite",spritenum:592,megaStone:{Kangaskhan:"Kangaskhan-Mega"},itemUser:["Kangaskhan"],num:675,gen:6,isNonstandard:"Past",shortDesc:"If held by a Kangaskhan, this item allows it to Mega Evolve in battle.",desc:"If held by a Kangaskhan, this item allows it to Mega Evolve in battle."},
kasibberry:{name:"Kasib Berry",spritenum:233,isBerry:true,naturalGift:{basePower:80,type:"Ghost"},num:196,gen:4,shortDesc:"Halves damage taken from a supereffective Ghost-type attack. Single use.",desc:"Halves damage taken from a supereffective Ghost-type attack. Single use."},
kebiaberry:{name:"Kebia Berry",spritenum:234,isBerry:true,naturalGift:{basePower:80,type:"Poison"},num:190,gen:4,shortDesc:"Halves damage taken from a supereffective Poison-type attack. Single use.",desc:"Halves damage taken from a supereffective Poison-type attack. Single use."},
keeberry:{name:"Kee Berry",spritenum:593,isBerry:true,naturalGift:{basePower:100,type:"Fairy"},num:687,gen:6,shortDesc:"Raises holder's Defense by 1 stage after it is hit by a physical attack. Single use.",desc:"Raises holder's Defense by 1 stage after it is hit by a physical attack. Single use."},
keldeonite:{name:"Keldeonite",spritenum:0,megaStone:{Keldeo:"Keldeo-Mega","Keldeo-Resolute":"Keldeo-Mega"},itemUser:["Keldeo"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.baseSpecies] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.baseSpecies));
        },num:-31,shortDesc:"If held by a Keldeo, this item allows it to Mega Evolve in battle.",desc:"If held by a Keldeo, this item allows it to Mega Evolve in battle."},
kelpsyberry:{name:"Kelpsy Berry",spritenum:235,isBerry:true,naturalGift:{basePower:90,type:"Fighting"},onEat:false,num:170,gen:3,shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
kingsrock:{name:"King's Rock",spritenum:236,fling:{basePower:30,volatileStatus:"flinch"},onModifyMovePriority:-1,num:221,gen:2,desc:"Holder's attacks without a chance to make the target flinch gain a 10% chance to make the target flinch. Evolves Poliwhirl into Politoed and Slowpoke into Slowking when traded.",shortDesc:"Holder's attacks without a chance to flinch gain a 10% chance to flinch."},
klocktowlite:{name:"Klocktowlite",spritenum:37,megaStone:{Klocktowl:"Klocktowl-Mega"},itemUser:["Klocktowl"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-30,shortDesc:"If held by a Klocktowl, this item allows it to Mega Evolve in battle.",desc:"If held by a Klocktowl, this item allows it to Mega Evolve in battle."},
kommoniumz:{name:"Kommonium Z",spritenum:690,onTakeItem:false,zMove:"Clangorous Soulblaze",zMoveFrom:"Clanging Scales",itemUser:["Kommo-o","Kommo-o-Totem"],num:926,gen:7,isNonstandard:"Past",shortDesc:"If held by a Kommo-o with Clanging Scales, it can use Clangorous Soulblaze.",desc:"If held by a Kommo-o with Clanging Scales, it can use Clangorous Soulblaze."},
laggingtail:{name:"Lagging Tail",spritenum:237,fling:{basePower:10},onFractionalPriority:-0.1,num:279,gen:4,shortDesc:"Holder moves last in its priority bracket.",desc:"Holder moves last in its priority bracket."},
lansatberry:{name:"Lansat Berry",spritenum:238,isBerry:true,naturalGift:{basePower:100,type:"Flying"},num:206,gen:3,shortDesc:"Holder gains the Focus Energy effect when at 1/4 max HP or less. Single use.",desc:"Holder gains the Focus Energy effect when at 1/4 max HP or less. Single use."},
latiasite:{name:"Latiasite",spritenum:629,megaStone:{Latias:"Latias-Mega"},itemUser:["Latias"],num:684,gen:6,isNonstandard:"Past",shortDesc:"If held by a Latias, this item allows her to Mega Evolve in battle.",desc:"If held by a Latias, this item allows her to Mega Evolve in battle."},
latiosite:{name:"Latiosite",spritenum:630,megaStone:{Latios:"Latios-Mega"},itemUser:["Latios"],num:685,gen:6,isNonstandard:"Past",shortDesc:"If held by a Latios, this item allows him to Mega Evolve in battle.",desc:"If held by a Latios, this item allows him to Mega Evolve in battle."},
laxincense:{name:"Lax Incense",spritenum:240,fling:{basePower:10},onModifyAccuracyPriority:-2,num:255,gen:3,isNonstandard:"Past",shortDesc:"The accuracy of attacks against the holder is 0.9x.",desc:"The accuracy of attacks against the holder is 0.9x."},
leafstone:{name:"Leaf Stone",spritenum:241,fling:{basePower:30},num:85,gen:1,desc:"Evolves Gloom into Vileplume, Weepinbell into Victreebel, Exeggcute into Exeggutor or Alolan Exeggutor, Eevee into Leafeon, Nuzleaf into Shiftry, and Pansage into Simisage when used.",shortDesc:"Evolves certain species of Pokemon when used."},
leek:{name:"Leek",fling:{basePower:60},spritenum:475,itemUser:["Farfetch’d","Farfetch’d-Galar","Sirfetch’d"],num:259,gen:8,isNonstandard:"Past",shortDesc:"If held by a Farfetch’d or Sirfetch’d, its critical hit ratio is raised by 2 stages.",desc:"If held by a Farfetch’d or Sirfetch’d, its critical hit ratio is raised by 2 stages."},
leftovers:{name:"Leftovers",spritenum:242,fling:{basePower:10},onResidualOrder:5,onResidualSubOrder:4,num:234,gen:2,shortDesc:"At the end of every turn, holder restores 1/16 of its max HP.",desc:"At the end of every turn, holder restores 1/16 of its max HP."},
leppaberry:{name:"Leppa Berry",spritenum:244,isBerry:true,naturalGift:{basePower:80,type:"Fighting"},num:154,gen:3,shortDesc:"Restores 10 PP to the first of the holder's moves to reach 0 PP. Single use.",desc:"Restores 10 PP to the first of the holder's moves to reach 0 PP. Single use."},
levelball:{name:"Level Ball",spritenum:246,num:493,gen:2,isPokeball:true,shortDesc:"A Poke Ball for catching Pokemon that are a lower level than your own.",desc:"A Poke Ball for catching Pokemon that are a lower level than your own."},
liechiberry:{name:"Liechi Berry",spritenum:248,isBerry:true,naturalGift:{basePower:100,type:"Grass"},num:201,gen:3,shortDesc:"Raises holder's Attack by 1 stage when at 1/4 max HP or less. Single use.",desc:"Raises holder's Attack by 1 stage when at 1/4 max HP or less. Single use."},
lifeorb:{name:"Life Orb",spritenum:249,fling:{basePower:30},num:270,gen:4,shortDesc:"Holder's attacks do 1.3x damage, and it loses 1/10 its max HP after the attack.",desc:"Holder's attacks do 1.3x damage, and it loses 1/10 its max HP after the attack."},
lightball:{name:"Light Ball",spritenum:251,fling:{basePower:30,status:"par"},onModifyAtkPriority:1,onModifySpAPriority:1,itemUser:["Pikachu","Pikachu-Cosplay","Pikachu-Rock-Star","Pikachu-Belle","Pikachu-Pop-Star","Pikachu-PhD","Pikachu-Libre","Pikachu-Original","Pikachu-Hoenn","Pikachu-Sinnoh","Pikachu-Unova","Pikachu-Kalos","Pikachu-Alola","Pikachu-Partner","Pikachu-Starter","Pikachu-World"],num:236,gen:2,shortDesc:"If held by a Pikachu, its Attack and Sp. Atk are doubled.",desc:"If held by a Pikachu, its Attack and Sp. Atk are doubled."},
lightclay:{name:"Light Clay",spritenum:252,fling:{basePower:30},num:269,gen:4,shortDesc:"Holder's use of Aurora Veil, Light Screen, or Reflect lasts 8 turns instead of 5.",desc:"Holder's use of Aurora Veil, Light Screen, or Reflect lasts 8 turns instead of 5."},
loadeddice:{name:"Loaded Dice",spritenum:751,fling:{basePower:30},num:1886,gen:9,desc:"The holder's moves that normally hit 2 to 5 times instead hit 4 or 5 times. If the first hit is successful, the holder's use of Triple Kick or Triple Axel hits 3 times, and Population Bomb hits 4 to 10 times, at random.",shortDesc:"Holder's moves that hit 2-5 times hit 4-5 times; Population Bomb hits 4-10 times."},
lopunnite:{name:"Lopunnite",spritenum:626,megaStone:{Lopunny:"Lopunny-Mega"},itemUser:["Lopunny"],num:768,gen:6,isNonstandard:"Past",shortDesc:"If held by a Lopunny, this item allows it to Mega Evolve in battle.",desc:"If held by a Lopunny, this item allows it to Mega Evolve in battle."},
loveball:{name:"Love Ball",spritenum:258,num:496,gen:2,isPokeball:true,shortDesc:"Poke Ball for catching Pokemon that are the opposite gender of your Pokemon.",desc:"Poke Ball for catching Pokemon that are the opposite gender of your Pokemon."},
lovesweet:{name:"Love Sweet",spritenum:705,fling:{basePower:10},num:1110,gen:8,shortDesc:"Evolves Milcery into Alcremie when held and spun around.",desc:"Evolves Milcery into Alcremie when held and spun around."},
lucarionite:{name:"Lucarionite",spritenum:594,megaStone:{Lucario:"Lucario-Mega"},itemUser:["Lucario"],num:673,gen:6,isNonstandard:"Past",shortDesc:"If held by a Lucario, this item allows it to Mega Evolve in battle.",desc:"If held by a Lucario, this item allows it to Mega Evolve in battle."},
lucarionitez:{name:"Lucarionite Z",spritenum:24,megaStone:{Lucario:"Lucario-Mega-Z"},itemUser:["Lucario"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2641,gen:9},
luckypunch:{name:"Lucky Punch",spritenum:261,fling:{basePower:40},itemUser:["Chansey"],num:256,gen:2,isNonstandard:"Past",shortDesc:"If held by a Chansey, its critical hit ratio is raised by 2 stages.",desc:"If held by a Chansey, its critical hit ratio is raised by 2 stages."},
lumberry:{name:"Lum Berry",spritenum:262,isBerry:true,naturalGift:{basePower:80,type:"Flying"},onAfterSetStatusPriority:-1,num:157,gen:3,shortDesc:"Holder cures itself if it has a non-volatile status or is confused. Single use.",desc:"Holder cures itself if it has a non-volatile status or is confused. Single use."},
luminousmoss:{name:"Luminous Moss",spritenum:595,fling:{basePower:30},boosts:{spd:1},num:648,gen:6,shortDesc:"Raises holder's Sp. Def by 1 stage if hit by a Water-type attack. Single use.",desc:"Raises holder's Sp. Def by 1 stage if hit by a Water-type attack. Single use."},
lunaliumz:{name:"Lunalium Z",spritenum:686,onTakeItem:false,zMove:"Menacing Moonraze Maelstrom",zMoveFrom:"Moongeist Beam",itemUser:["Lunala","Necrozma-Dawn-Wings"],num:922,gen:7,isNonstandard:"Past",shortDesc:"Lunala or Dawn Wings Necrozma with Moongeist Beam can use a special Z-Move.",desc:"Lunala or Dawn Wings Necrozma with Moongeist Beam can use a special Z-Move."},
lureball:{name:"Lure Ball",spritenum:264,num:494,gen:2,isPokeball:true,shortDesc:"A Poke Ball for catching Pokemon hooked by a Rod when fishing.",desc:"A Poke Ball for catching Pokemon hooked by a Rod when fishing."},
lustrousglobe:{name:"Lustrous Globe",spritenum:742,onBasePowerPriority:15,forcedForme:"Palkia-Origin",itemUser:["Palkia-Origin"],num:1778,gen:8,shortDesc:"If held by a Palkia, its Water- and Dragon-type attacks have 1.2x power.",desc:"If held by a Palkia, its Water- and Dragon-type attacks have 1.2x power."},
lustrousorb:{name:"Lustrous Orb",spritenum:265,fling:{basePower:60},onBasePowerPriority:15,itemUser:["Palkia"],num:136,gen:4,shortDesc:"If held by a Palkia, its Water- and Dragon-type attacks have 1.2x power.",desc:"If held by a Palkia, its Water- and Dragon-type attacks have 1.2x power."},
luxuryball:{name:"Luxury Ball",spritenum:266,num:11,gen:3,isPokeball:true,shortDesc:"A comfortable Poke Ball that makes a caught wild Pokemon quickly grow friendly.",desc:"A comfortable Poke Ball that makes a caught wild Pokemon quickly grow friendly."},
lycaniumz:{name:"Lycanium Z",spritenum:689,onTakeItem:false,zMove:"Splintered Stormshards",zMoveFrom:"Stone Edge",itemUser:["Lycanroc","Lycanroc-Midnight","Lycanroc-Dusk"],num:925,gen:7,isNonstandard:"Past",shortDesc:"If held by a Lycanroc forme with Stone Edge, it can use Splintered Stormshards.",desc:"If held by a Lycanroc forme with Stone Edge, it can use Splintered Stormshards."},
machobrace:{name:"Macho Brace",spritenum:269,ignoreKlutz:true,fling:{basePower:60},num:215,gen:3,isNonstandard:"Past",shortDesc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect.",desc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect."},
magearnite:{name:"Magearnite",spritenum:0,megaStone:{Magearna:"Magearna-Mega","Magearna-Original":"Magearna-Original-Mega"},itemUser:["Magearna","Magearna-Original"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:2646,gen:9},
magmarizer:{name:"Magmarizer",spritenum:272,fling:{basePower:80},num:323,gen:4,shortDesc:"Evolves Magmar into Magmortar when traded.",desc:"Evolves Magmar into Magmortar when traded."},
magnet:{name:"Magnet",spritenum:273,fling:{basePower:30},onBasePowerPriority:15,num:242,gen:2,shortDesc:"Holder's Electric-type attacks have 1.2x power.",desc:"Holder's Electric-type attacks have 1.2x power."},
magoberry:{name:"Mago Berry",spritenum:274,isBerry:true,naturalGift:{basePower:80,type:"Ghost"},num:161,gen:3,shortDesc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -Spe Nature. Single use.",desc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -Spe Nature. Single use."},
magostberry:{name:"Magost Berry",spritenum:275,isBerry:true,naturalGift:{basePower:90,type:"Rock"},onEat:false,num:176,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
mail:{name:"Mail",spritenum:403,num:137,gen:2,isNonstandard:"Past",shortDesc:"Cannot be given to or taken from a Pokemon, except by Covet/Knock Off/Thief.",desc:"Cannot be given to or taken from a Pokemon, except by Covet/Knock Off/Thief."},
malamarite:{name:"Malamarite",spritenum:563,megaStone:{Malamar:"Malamar-Mega"},itemUser:["Malamar"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2580,gen:9,shortDesc:"If held by a Malamar, this item allows it to Mega Evolve in battle.",desc:"If held by a Malamar, this item allows it to Mega Evolve in battle."},
maliciousarmor:{name:"Malicious Armor",spritenum:744,fling:{basePower:30},num:1861,gen:9,shortDesc:"Evolves Charcadet into Ceruledge when used.",desc:"Evolves Charcadet into Ceruledge when used."},
manaphite:{name:"Manaphite",spritenum:0,megaStone:{Manaphy:"Manaphy-Mega"},itemUser:["Manaphy"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:-23,shortDesc:"If held by a Manaphy, this item allows it to Mega Evolve in battle.",desc:"If held by a Manaphy, this item allows it to Mega Evolve in battle."},
manectite:{name:"Manectite",spritenum:596,megaStone:{Manectric:"Manectric-Mega"},itemUser:["Manectric"],num:682,gen:6,isNonstandard:"Past",shortDesc:"If held by a Manectric, this item allows it to Mega Evolve in battle.",desc:"If held by a Manectric, this item allows it to Mega Evolve in battle."},
marangaberry:{name:"Maranga Berry",spritenum:597,isBerry:true,naturalGift:{basePower:100,type:"Dark"},num:688,gen:6,shortDesc:"Raises holder's Sp. Def by 1 stage after it is hit by a special attack. Single use.",desc:"Raises holder's Sp. Def by 1 stage after it is hit by a special attack. Single use."},
marshadiumz:{name:"Marshadium Z",spritenum:654,onTakeItem:false,zMove:"Soul-Stealing 7-Star Strike",zMoveFrom:"Spectral Thief",itemUser:["Marshadow"],num:802,gen:7,isNonstandard:"Past",shortDesc:"If held by Marshadow with Spectral Thief, it can use Soul-Stealing 7-Star Strike.",desc:"If held by Marshadow with Spectral Thief, it can use Soul-Stealing 7-Star Strike."},
masterball:{name:"Master Ball",spritenum:276,num:1,gen:1,isPokeball:true,shortDesc:"The best Ball with the ultimate performance. It will catch any wild Pokemon.",desc:"The best Ball with the ultimate performance. It will catch any wild Pokemon."},
masterpieceteacup:{name:"Masterpiece Teacup",spritenum:757,fling:{basePower:80},num:2404,gen:9,shortDesc:"Evolves Poltchageist-Artisan into Sinistcha-Masterpiece when used.",desc:"Evolves Poltchageist-Artisan into Sinistcha-Masterpiece when used."},
mawilite:{name:"Mawilite",spritenum:598,megaStone:{Mawile:"Mawile-Mega"},itemUser:["Mawile"],num:681,gen:6,isNonstandard:"Past",shortDesc:"If held by a Mawile, this item allows it to Mega Evolve in battle.",desc:"If held by a Mawile, this item allows it to Mega Evolve in battle."},
meadowplate:{name:"Meadow Plate",spritenum:282,onPlate:"Grass",onBasePowerPriority:15,forcedForme:"Arceus-Grass",num:301,gen:4,shortDesc:"Holder's Grass-type attacks have 1.2x power. Judgment is Grass type.",desc:"Holder's Grass-type attacks have 1.2x power. Judgment is Grass type."},
medichamite:{name:"Medichamite",spritenum:599,megaStone:{Medicham:"Medicham-Mega"},itemUser:["Medicham"],num:665,gen:6,isNonstandard:"Past",shortDesc:"If held by a Medicham, this item allows it to Mega Evolve in battle.",desc:"If held by a Medicham, this item allows it to Mega Evolve in battle."},
meganiumite:{name:"Meganiumite",spritenum:548,megaStone:{Meganium:"Meganium-Mega"},itemUser:["Meganium"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2563,gen:9,shortDesc:"If held by a Meganium, this item allows it to Mega Evolve in battle.",desc:"If held by a Meganium, this item allows it to Mega Evolve in battle."},
mentalherb:{name:"Mental Herb",spritenum:285,fling:{basePower:10},num:219,gen:3,shortDesc:"Cures holder of Attract, Disable, Encore, Heal Block, Taunt, Torment. Single use.",desc:"Cures holder of Attract, Disable, Encore, Heal Block, Taunt, Torment. Single use."},
meowsticite:{name:"Meowsticite",spritenum:0,megaStone:{Meowstic:"Meowstic-M-Mega","Meowstic-F":"Meowstic-F-Mega"},itemUser:["Meowstic","Meowstic-F"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:2643,gen:9},
metagrossite:{name:"Metagrossite",spritenum:618,megaStone:{Metagross:"Metagross-Mega"},itemUser:["Metagross"],num:758,gen:6,isNonstandard:"Past",shortDesc:"If held by a Metagross, this item allows it to Mega Evolve in battle.",desc:"If held by a Metagross, this item allows it to Mega Evolve in battle."},
metalalloy:{name:"Metal Alloy",spritenum:761,num:2482,gen:9,shortDesc:"Evolves Duraludon into Archaludon when used.",desc:"Evolves Duraludon into Archaludon when used."},
metalcoat:{name:"Metal Coat",spritenum:286,fling:{basePower:30},onBasePowerPriority:15,num:233,gen:2,desc:"Holder's Steel-type attacks have 1.2x power. Evolves Onix into Steelix and Scyther into Scizor when traded.",shortDesc:"Holder's Steel-type attacks have 1.2x power."},
metalpowder:{name:"Metal Powder",fling:{basePower:10},spritenum:287,onModifyDefPriority:2,itemUser:["Ditto"],num:257,gen:2,isNonstandard:"Past",shortDesc:"If held by a Ditto that hasn't Transformed, its Defense is doubled.",desc:"If held by a Ditto that hasn't Transformed, its Defense is doubled."},
metronome:{name:"Metronome",spritenum:289,fling:{basePower:30},condition:{onTryMovePriority:-2},num:277,gen:4,shortDesc:"Damage of moves used on consecutive turns is increased. Max 2x after 5 turns.",desc:"Damage of moves used on consecutive turns is increased. Max 2x after 5 turns."},
mewniumz:{name:"Mewnium Z",spritenum:658,onTakeItem:false,zMove:"Genesis Supernova",zMoveFrom:"Psychic",itemUser:["Mew"],num:806,gen:7,isNonstandard:"Past",shortDesc:"If held by a Mew with Psychic, it can use Genesis Supernova.",desc:"If held by a Mew with Psychic, it can use Genesis Supernova."},
mewrainiumz:{name:"Mewrainium Z",spritenum:646,onTakeItem:false,zMove:"A Thousand Moons",zMoveFrom:"New Moon",itemUser:["Mewrai"],num:-48,shortDesc:"If held by Mewrai with New Moon, lets it use A Thousand Moons.",desc:"If held by Mewrai with New Moon, lets it use A Thousand Moons."},
mewtwonitex:{name:"Mewtwonite X",spritenum:600,megaStone:{Mewtwo:"Mewtwo-Mega-X"},itemUser:["Mewtwo"],num:662,gen:6,isNonstandard:"Past",shortDesc:"If held by a Mewtwo, this item allows it to Mega Evolve in battle.",desc:"If held by a Mewtwo, this item allows it to Mega Evolve in battle."},
mewtwonitey:{name:"Mewtwonite Y",spritenum:601,megaStone:{Mewtwo:"Mewtwo-Mega-Y"},itemUser:["Mewtwo"],num:663,gen:6,isNonstandard:"Past",shortDesc:"If held by a Mewtwo, this item allows it to Mega Evolve in battle.",desc:"If held by a Mewtwo, this item allows it to Mega Evolve in battle."},
micleberry:{name:"Micle Berry",spritenum:290,isBerry:true,naturalGift:{basePower:100,type:"Rock"},condition:{duration:2},num:209,gen:4,shortDesc:"Holder's next move has 1.2x accuracy when at 1/4 max HP or less. Single use.",desc:"Holder's next move has 1.2x accuracy when at 1/4 max HP or less. Single use."},
mimikiumz:{name:"Mimikium Z",spritenum:688,onTakeItem:false,zMove:"Let's Snuggle Forever",zMoveFrom:"Play Rough",itemUser:["Mimikyu","Mimikyu-Busted","Mimikyu-Totem","Mimikyu-Busted-Totem"],num:924,isNonstandard:"Past",gen:7,shortDesc:"If held by a Mimikyu with Play Rough, it can use Let's Snuggle Forever.",desc:"If held by a Mimikyu with Play Rough, it can use Let's Snuggle Forever."},
minddrive:{name:"Mind Drive",spritenum:291,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2047) ||
                pokemon.baseSpecies.num === 2047) {
                return false;
            }
            return true;
        },onUpdate(pokemon) {
            if ((pokemon.driveused === true)) {
                return;
            }
            else {
                if (pokemon.species.name === "Iron Pilot-Mind" &&
                    pokemon.hasAbility("quarkdrive") &&
                    !this.field.isTerrain("electricterrain")) {
                    pokemon.addVolatile("quarkdrive");
                    pokemon.driveused = true;
                }
            }
        },onDrive:"Psychic",forcedForme:"Iron Pilot-Mind",itemUser:["Iron Pilot-Mind"],num:-17,shortDesc:"Holder's Techno Beam is Psychic type.",desc:"Holder's Techno Beam is Psychic type."},
mindplate:{name:"Mind Plate",spritenum:291,onPlate:"Psychic",onBasePowerPriority:15,forcedForme:"Arceus-Psychic",num:307,gen:4,shortDesc:"Holder's Psychic-type attacks have 1.2x power. Judgment is Psychic type.",desc:"Holder's Psychic-type attacks have 1.2x power. Judgment is Psychic type."},
miracleseed:{name:"Miracle Seed",fling:{basePower:30},spritenum:292,onBasePowerPriority:15,num:239,gen:2,shortDesc:"Holder's Grass-type attacks have 1.2x power.",desc:"Holder's Grass-type attacks have 1.2x power."},
mirrorherb:{name:"Mirror Herb",spritenum:748,fling:{basePower:30},onAnySwitchInPriority:-3,onResidualOrder:29,num:1883,gen:9,shortDesc:"When an opposing Pokemon raises a stat stage, the holder copies it. Single use.",desc:"When an opposing Pokemon raises a stat stage, the holder copies it. Single use."},
mistyseed:{name:"Misty Seed",spritenum:666,fling:{basePower:10},onSwitchInPriority:-1,boosts:{spd:1},num:883,gen:7,shortDesc:"If the terrain is Misty Terrain, raises holder's Sp. Def by 1 stage. Single use.",desc:"If the terrain is Misty Terrain, raises holder's Sp. Def by 1 stage. Single use."},
moonball:{name:"Moon Ball",spritenum:294,num:498,gen:2,isPokeball:true,shortDesc:"A Poke Ball for catching Pokemon that evolve using the Moon Stone.",desc:"A Poke Ball for catching Pokemon that evolve using the Moon Stone."},
moonstone:{name:"Moon Stone",spritenum:295,fling:{basePower:30},num:81,gen:1,desc:"Evolves Nidorina into Nidoqueen, Nidorino into Nidoking, Clefairy into Clefable, Jigglypuff into Wigglytuff, Skitty into Delcatty, and Munna into Musharna when used.",shortDesc:"Evolves certain species of Pokemon when used."},
muscleband:{name:"Muscle Band",spritenum:297,fling:{basePower:10},onBasePowerPriority:16,num:266,gen:4,shortDesc:"Holder's physical attacks have 1.1x power.",desc:"Holder's physical attacks have 1.1x power."},
mysticwater:{name:"Mystic Water",spritenum:300,fling:{basePower:30},onBasePowerPriority:15,num:243,gen:2,shortDesc:"Holder's Water-type attacks have 1.2x power.",desc:"Holder's Water-type attacks have 1.2x power."},
necromausite:{name:"Necromausite",spritenum:577,megaStone:{Necromauser:"Necromauser-Mega"},itemUser:["Necromauser"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:-26,gen:6,shortDesc:"If held by a Necromauser, this item allows it to Mega Evolve in battle.",desc:"If held by a Necromauser, this item allows it to Mega Evolve in battle."},
slaughtermausite:{name:"Slaughtermausite",spritenum:591,megaStone:{Slaughtermaus:"Slaughtermaus-Mega"},itemUser:["Slaughtermaus"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:-27,gen:6,shortDesc:"If held by a Slaughtermaus, this item allows it to Mega Evolve in battle.",desc:"If held by a Slaughtermaus, this item allows it to Mega Evolve in battle."},
nanabberry:{name:"Nanab Berry",spritenum:302,isBerry:true,naturalGift:{basePower:90,type:"Water"},onEat:false,num:166,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
nestball:{name:"Nest Ball",spritenum:303,num:8,gen:3,isPokeball:true,shortDesc:"A Poke Ball that works especially well on weaker Pokemon in the wild.",desc:"A Poke Ball that works especially well on weaker Pokemon in the wild."},
netball:{name:"Net Ball",spritenum:304,num:6,gen:3,isPokeball:true,shortDesc:"A Poke Ball that works especially well on Water- and Bug-type Pokemon.",desc:"A Poke Ball that works especially well on Water- and Bug-type Pokemon."},
nevermeltice:{name:"Never-Melt Ice",spritenum:305,fling:{basePower:30},onBasePowerPriority:15,num:246,gen:2,shortDesc:"Holder's Ice-type attacks have 1.2x power.",desc:"Holder's Ice-type attacks have 1.2x power."},
nomelberry:{name:"Nomel Berry",spritenum:306,isBerry:true,naturalGift:{basePower:90,type:"Dragon"},onEat:false,num:178,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
normalgem:{name:"Normal Gem",spritenum:307,isGem:true,num:564,gen:5,shortDesc:"Holder's first successful Normal-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Normal-type attack will have 1.3x power. Single use."},
normaliumz:{name:"Normalium Z",spritenum:631,onTakeItem:false,zMove:true,zMoveType:"Normal",num:776,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Normal move, this item allows it to use a Normal Z-Move.",desc:"If holder has a Normal move, this item allows it to use a Normal Z-Move."},
occaberry:{name:"Occa Berry",spritenum:311,isBerry:true,naturalGift:{basePower:80,type:"Fire"},num:184,gen:4,shortDesc:"Halves damage taken from a supereffective Fire-type attack. Single use.",desc:"Halves damage taken from a supereffective Fire-type attack. Single use."},
oddincense:{name:"Odd Incense",spritenum:312,fling:{basePower:10},onBasePowerPriority:15,num:314,gen:4,isNonstandard:"Past",shortDesc:"Holder's Psychic-type attacks have 1.2x power.",desc:"Holder's Psychic-type attacks have 1.2x power."},
oldamber:{name:"Old Amber",spritenum:314,fling:{basePower:100},num:103,gen:3,isNonstandard:"Past",shortDesc:"Can be revived into Aerodactyl.",desc:"Can be revived into Aerodactyl."},
oranberry:{name:"Oran Berry",spritenum:319,isBerry:true,naturalGift:{basePower:80,type:"Poison"},num:155,gen:3,shortDesc:"Restores 10 HP when at 1/2 max HP or less. Single use.",desc:"Restores 10 HP when at 1/2 max HP or less. Single use."},
ovalstone:{name:"Oval Stone",spritenum:321,fling:{basePower:80},num:110,gen:4,shortDesc:"Evolves Happiny into Chansey when held and leveled up during the day.",desc:"Evolves Happiny into Chansey when held and leveled up during the day."},
pamtreberry:{name:"Pamtre Berry",spritenum:323,isBerry:true,naturalGift:{basePower:90,type:"Steel"},onEat:false,num:180,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
parkball:{name:"Park Ball",spritenum:325,num:500,gen:4,isPokeball:true,isNonstandard:"Unobtainable",shortDesc:"A special Poke Ball for the Pal Park.",desc:"A special Poke Ball for the Pal Park."},
passhoberry:{name:"Passho Berry",spritenum:329,isBerry:true,naturalGift:{basePower:80,type:"Water"},num:185,gen:4,shortDesc:"Halves damage taken from a supereffective Water-type attack. Single use.",desc:"Halves damage taken from a supereffective Water-type attack. Single use."},
payapaberry:{name:"Payapa Berry",spritenum:330,isBerry:true,naturalGift:{basePower:80,type:"Psychic"},num:193,gen:4,shortDesc:"Halves damage taken from a supereffective Psychic-type attack. Single use.",desc:"Halves damage taken from a supereffective Psychic-type attack. Single use."},
pechaberry:{name:"Pecha Berry",spritenum:333,isBerry:true,naturalGift:{basePower:80,type:"Electric"},num:151,gen:3,shortDesc:"Holder is cured if it is poisoned. Single use.",desc:"Holder is cured if it is poisoned. Single use."},
persimberry:{name:"Persim Berry",spritenum:334,isBerry:true,naturalGift:{basePower:80,type:"Ground"},num:156,gen:3,shortDesc:"Holder is cured if it is confused. Single use.",desc:"Holder is cured if it is confused. Single use."},
petayaberry:{name:"Petaya Berry",spritenum:335,isBerry:true,naturalGift:{basePower:100,type:"Poison"},num:204,gen:3,shortDesc:"Raises holder's Sp. Atk by 1 stage when at 1/4 max HP or less. Single use.",desc:"Raises holder's Sp. Atk by 1 stage when at 1/4 max HP or less. Single use."},
pidgeotite:{name:"Pidgeotite",spritenum:622,megaStone:{Pidgeot:"Pidgeot-Mega"},itemUser:["Pidgeot"],num:762,gen:6,isNonstandard:"Past",shortDesc:"If held by a Pidgeot, this item allows it to Mega Evolve in battle.",desc:"If held by a Pidgeot, this item allows it to Mega Evolve in battle."},
pikaniumz:{name:"Pikanium Z",spritenum:649,onTakeItem:false,zMove:"Catastropika",zMoveFrom:"Volt Tackle",itemUser:["Pikachu"],num:794,gen:7,isNonstandard:"Past",shortDesc:"If held by a Pikachu with Volt Tackle, it can use Catastropika.",desc:"If held by a Pikachu with Volt Tackle, it can use Catastropika."},
pikashuniumz:{name:"Pikashunium Z",spritenum:659,onTakeItem:false,zMove:"10,000,000 Volt Thunderbolt",zMoveFrom:"Thunderbolt",itemUser:["Pikachu-Original","Pikachu-Hoenn","Pikachu-Sinnoh","Pikachu-Unova","Pikachu-Kalos","Pikachu-Alola","Pikachu-Partner"],num:836,isNonstandard:"Past",gen:7,shortDesc:"If held by cap Pikachu with Thunderbolt, it can use 10,000,000 Volt Thunderbolt.",desc:"If held by cap Pikachu with Thunderbolt, it can use 10,000,000 Volt Thunderbolt."},
pinapberry:{name:"Pinap Berry",spritenum:337,isBerry:true,naturalGift:{basePower:90,type:"Grass"},onEat:false,num:168,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
pinsirite:{name:"Pinsirite",spritenum:602,megaStone:{Pinsir:"Pinsir-Mega"},itemUser:["Pinsir"],num:671,gen:6,isNonstandard:"Past",shortDesc:"If held by a Pinsir, this item allows it to Mega Evolve in battle.",desc:"If held by a Pinsir, this item allows it to Mega Evolve in battle."},
pixiedrive:{name:"Pixie Drive",spritenum:610,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2047) ||
                pokemon.baseSpecies.num === 2047) {
                return false;
            }
            return true;
        },onUpdate(pokemon) {
            if ((pokemon.driveused === true)) {
                return;
            }
            else {
                if (pokemon.species.name === "Iron Pilot-Pixie" &&
                    pokemon.hasAbility("quarkdrive") &&
                    !this.field.isTerrain("electricterrain")) {
                    pokemon.addVolatile("quarkdrive");
                    pokemon.driveused = true;
                }
            }
        },onDrive:"Fairy",forcedForme:"Iron Pilot-Pixie",itemUser:["Iron Pilot-Pixie"],num:-16,shortDesc:"Holder's Techo Beam is Fairy type.",desc:"Holder's Techo Beam is Fairy type."},
pixieplate:{name:"Pixie Plate",spritenum:610,onPlate:"Fairy",onBasePowerPriority:15,forcedForme:"Arceus-Fairy",num:644,gen:6,shortDesc:"Holder's Fairy-type attacks have 1.2x power. Judgment is Fairy type.",desc:"Holder's Fairy-type attacks have 1.2x power. Judgment is Fairy type."},
plumefossil:{name:"Plume Fossil",spritenum:339,fling:{basePower:100},num:573,gen:5,isNonstandard:"Past",shortDesc:"Can be revived into Archen.",desc:"Can be revived into Archen."},
poisonbarb:{name:"Poison Barb",spritenum:343,fling:{basePower:70,status:"psn"},onBasePowerPriority:15,num:245,gen:2,shortDesc:"Holder's Poison-type attacks have 1.2x power.",desc:"Holder's Poison-type attacks have 1.2x power."},
poisongem:{name:"Poison Gem",spritenum:344,isGem:true,num:554,gen:5,shortDesc:"Holder's first successful Poison-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Poison-type attack will have 1.3x power. Single use."},
poisoniumz:{name:"Poisonium Z",spritenum:638,onPlate:"Poison",onTakeItem:false,zMove:true,zMoveType:"Poison",forcedForme:"Arceus-Poison",num:783,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Poison move, this item allows it to use a Poison Z-Move.",desc:"If holder has a Poison move, this item allows it to use a Poison Z-Move."},
poisonmemory:{name:"Poison Memory",spritenum:670,onMemory:"Poison",forcedForme:"Silvally-Poison",itemUser:["Silvally-Poison"],num:906,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Poison type.",desc:"Holder's Multi-Attack is Poison type."},
pokeball:{name:"Poke Ball",spritenum:345,num:4,gen:1,isPokeball:true,shortDesc:"A device for catching wild Pokemon. It is designed as a capsule system.",desc:"A device for catching wild Pokemon. It is designed as a capsule system."},
pomegberry:{name:"Pomeg Berry",spritenum:351,isBerry:true,naturalGift:{basePower:90,type:"Ice"},onEat:false,num:169,gen:3,shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
poweranklet:{name:"Power Anklet",spritenum:354,ignoreKlutz:true,fling:{basePower:70},num:293,gen:4,shortDesc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect.",desc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect."},
powerband:{name:"Power Band",spritenum:355,ignoreKlutz:true,fling:{basePower:70},num:292,gen:4,shortDesc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect.",desc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect."},
powerbelt:{name:"Power Belt",spritenum:356,ignoreKlutz:true,fling:{basePower:70},num:290,gen:4,shortDesc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect.",desc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect."},
powerbracer:{name:"Power Bracer",spritenum:357,ignoreKlutz:true,fling:{basePower:70},num:289,gen:4,shortDesc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect.",desc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect."},
powerherb:{name:"Power Herb",spritenum:358,fling:{basePower:10},num:271,gen:4,shortDesc:"Holder's two-turn moves complete in one turn (except Sky Drop). Single use.",desc:"Holder's two-turn moves complete in one turn (except Sky Drop). Single use."},
powerlens:{name:"Power Lens",spritenum:359,ignoreKlutz:true,fling:{basePower:70},num:291,gen:4,shortDesc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect.",desc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect."},
powerweight:{name:"Power Weight",spritenum:360,ignoreKlutz:true,fling:{basePower:70},num:294,gen:4,shortDesc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect.",desc:"Holder's Speed is halved. The Klutz Ability does not ignore this effect."},
premierball:{name:"Premier Ball",spritenum:363,num:12,gen:3,isPokeball:true,shortDesc:"A rare Poke Ball that has been crafted to commemorate an event.",desc:"A rare Poke Ball that has been crafted to commemorate an event."},
prettyfeather:{name:"Pretty Feather",spritenum:1,fling:{basePower:20},num:571,gen:5,shortDesc:"Though this feather is beautiful, it's just a regular feather and has no effect.",desc:"Though this feather is beautiful, it's just a regular feather and has no effect."},
primariumz:{name:"Primarium Z",spritenum:652,onTakeItem:false,zMove:"Oceanic Operetta",zMoveFrom:"Sparkling Aria",itemUser:["Primarina"],num:800,gen:7,isNonstandard:"Past",shortDesc:"If held by a Primarina with Sparkling Aria, it can use Oceanic Operetta.",desc:"If held by a Primarina with Sparkling Aria, it can use Oceanic Operetta."},
prismscale:{name:"Prism Scale",spritenum:365,fling:{basePower:30},num:537,gen:5,shortDesc:"Evolves Feebas into Milotic when traded.",desc:"Evolves Feebas into Milotic when traded."},
protectivepads:{name:"Protective Pads",spritenum:663,fling:{basePower:30},num:880,gen:7,shortDesc:"Holder's moves are protected from adverse contact effects, except Pickpocket.",desc:"Holder's moves are protected from adverse contact effects, except Pickpocket."},
protector:{name:"Protector",spritenum:367,fling:{basePower:80},num:321,gen:4,shortDesc:"Evolves Rhydon into Rhyperior when traded.",desc:"Evolves Rhydon into Rhyperior when traded."},
psychicgem:{name:"Psychic Gem",spritenum:369,isGem:true,num:557,gen:5,shortDesc:"Holder's first successful Psychic-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Psychic-type attack will have 1.3x power. Single use."},
psychicmemory:{name:"Psychic Memory",spritenum:680,onMemory:"Psychic",forcedForme:"Silvally-Psychic",itemUser:["Silvally-Psychic"],num:916,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Psychic type.",desc:"Holder's Multi-Attack is Psychic type."},
psychicseed:{name:"Psychic Seed",spritenum:665,fling:{basePower:10},onSwitchInPriority:-1,boosts:{spd:1},num:882,gen:7,shortDesc:"If the terrain is Psychic Terrain, raises holder's Sp. Def by 1 stage. Single use.",desc:"If the terrain is Psychic Terrain, raises holder's Sp. Def by 1 stage. Single use."},
psychiumz:{name:"Psychium Z",spritenum:641,onPlate:"Psychic",onTakeItem:false,zMove:true,zMoveType:"Psychic",forcedForme:"Arceus-Psychic",num:786,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Psychic move, this item allows it to use a Psychic Z-Move.",desc:"If holder has a Psychic move, this item allows it to use a Psychic Z-Move."},
punchingglove:{name:"Punching Glove",spritenum:749,fling:{basePower:30},onBasePowerPriority:23,onModifyMovePriority:1,num:1884,gen:9,shortDesc:"Holder's punch-based attacks have 1.1x power and do not make contact.",desc:"Holder's punch-based attacks have 1.1x power and do not make contact."},
pyroarite:{name:"Pyroarite",spritenum:561,megaStone:{Pyroar:"Pyroar-Mega"},itemUser:["Pyroar"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2578,gen:9,shortDesc:"If held by a Pyroar, this item allows it to Mega Evolve in battle.",desc:"If held by a Pyroar, this item allows it to Mega Evolve in battle."},
qualotberry:{name:"Qualot Berry",spritenum:371,isBerry:true,naturalGift:{basePower:90,type:"Poison"},onEat:false,num:171,gen:3,shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
quickball:{name:"Quick Ball",spritenum:372,num:15,gen:4,isPokeball:true,shortDesc:"A Poke Ball that provides a better catch rate at the start of a wild encounter.",desc:"A Poke Ball that provides a better catch rate at the start of a wild encounter."},
quickclaw:{onFractionalPriorityPriority:-2,name:"Quick Claw",spritenum:373,fling:{basePower:80},num:217,gen:2,shortDesc:"Each turn, holder has a 20% chance to move first in its priority bracket.",desc:"Each turn, holder has a 20% chance to move first in its priority bracket."},
quickpowder:{name:"Quick Powder",spritenum:374,fling:{basePower:10},itemUser:["Ditto"],num:274,gen:4,isNonstandard:"Past",shortDesc:"If held by a Ditto that hasn't Transformed, its Speed is doubled.",desc:"If held by a Ditto that hasn't Transformed, its Speed is doubled."},
rabutaberry:{name:"Rabuta Berry",spritenum:375,isBerry:true,naturalGift:{basePower:90,type:"Ghost"},onEat:false,num:177,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
raichunitex:{name:"Raichunite X",spritenum:25,megaStone:{Raichu:"Raichu-Mega-X"},itemUser:["Raichu"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2635,gen:9,shortDesc:"If held by a Raichu, this item allows it to Mega Evolve in battle.",desc:"If held by a Raichu, this item allows it to Mega Evolve in battle."},
raichunitey:{name:"Raichunite Y",spritenum:26,megaStone:{Raichu:"Raichu-Mega-Y"},itemUser:["Raichu"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2636,gen:9,shortDesc:"If held by a Raichu, this item allows it to Mega Evolve in battle.",desc:"If held by a Raichu, this item allows it to Mega Evolve in battle."},
rarebone:{name:"Rare Bone",spritenum:379,fling:{basePower:100},num:106,gen:4,shortDesc:"No competitive use other than when used with Fling.",desc:"No competitive use other than when used with Fling."},
rawstberry:{name:"Rawst Berry",spritenum:381,isBerry:true,naturalGift:{basePower:80,type:"Grass"},num:152,gen:3,shortDesc:"Holder is cured if it is burned. Single use.",desc:"Holder is cured if it is burned. Single use."},
razorclaw:{name:"Razor Claw",spritenum:382,fling:{basePower:80},num:326,gen:4,desc:"Holder's critical hit ratio is raised by 1 stage. Evolves Sneasel into Weavile when held and leveled up during the night.",shortDesc:"Holder's critical hit ratio is raised by 1 stage."},
razorfang:{name:"Razor Fang",spritenum:383,fling:{basePower:30,volatileStatus:"flinch"},onModifyMovePriority:-1,num:327,gen:4,desc:"Holder's attacks without a chance to make the target flinch gain a 10% chance to make the target flinch. Evolves Gligar into Gliscor when held and leveled up during the night.",shortDesc:"Holder's attacks without a chance to flinch gain a 10% chance to flinch."},
razzberry:{name:"Razz Berry",spritenum:384,isBerry:true,naturalGift:{basePower:80,type:"Steel"},onEat:false,num:164,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
reapercloth:{name:"Reaper Cloth",spritenum:385,fling:{basePower:10},num:325,gen:4,shortDesc:"Evolves Dusclops into Dusknoir when traded.",desc:"Evolves Dusclops into Dusknoir when traded."},
redcard:{name:"Red Card",spritenum:387,fling:{basePower:10},num:542,gen:5,shortDesc:"If holder survives a hit, attacker is forced to switch to a random ally. Single use.",desc:"If holder survives a hit, attacker is forced to switch to a random ally. Single use."},
redorb:{name:"Red Orb",spritenum:390,onSwitchInPriority:-1,itemUser:["Groudon"],isPrimalOrb:true,num:534,gen:6,isNonstandard:"Past",shortDesc:"If held by a Groudon, this item triggers its Primal Reversion in battle.",desc:"If held by a Groudon, this item triggers its Primal Reversion in battle."},
repeatball:{name:"Repeat Ball",spritenum:401,num:9,gen:3,isPokeball:true,shortDesc:"A Poke Ball that works well on Pokemon species that were previously caught.",desc:"A Poke Ball that works well on Pokemon species that were previously caught."},
ribbonsweet:{name:"Ribbon Sweet",spritenum:710,fling:{basePower:10},num:1115,gen:8,shortDesc:"Evolves Milcery into Alcremie when held and spun around.",desc:"Evolves Milcery into Alcremie when held and spun around."},
rindoberry:{name:"Rindo Berry",spritenum:409,isBerry:true,naturalGift:{basePower:80,type:"Grass"},num:187,gen:4,shortDesc:"Halves damage taken from a supereffective Grass-type attack. Single use.",desc:"Halves damage taken from a supereffective Grass-type attack. Single use."},
ringtarget:{name:"Ring Target",spritenum:410,fling:{basePower:10},onNegateImmunity:false,num:543,gen:5,shortDesc:"The holder's type immunities granted solely by its typing are negated.",desc:"The holder's type immunities granted solely by its typing are negated."},
rockgem:{name:"Rock Gem",spritenum:415,isGem:true,num:559,gen:5,shortDesc:"Holder's first successful Rock-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Rock-type attack will have 1.3x power. Single use."},
rockincense:{name:"Rock Incense",spritenum:416,fling:{basePower:10},onBasePowerPriority:15,num:315,gen:4,isNonstandard:"Past",shortDesc:"Holder's Rock-type attacks have 1.2x power.",desc:"Holder's Rock-type attacks have 1.2x power."},
rockiumz:{name:"Rockium Z",spritenum:643,onPlate:"Rock",onTakeItem:false,zMove:true,zMoveType:"Rock",forcedForme:"Arceus-Rock",num:788,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Rock move, this item allows it to use a Rock Z-Move.",desc:"If holder has a Rock move, this item allows it to use a Rock Z-Move."},
rockmemory:{name:"Rock Memory",spritenum:672,onMemory:"Rock",forcedForme:"Silvally-Rock",itemUser:["Silvally-Rock"],num:908,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Rock type.",desc:"Holder's Multi-Attack is Rock type."},
rockyhelmet:{name:"Rocky Helmet",spritenum:417,fling:{basePower:60},onDamagingHitOrder:2,num:540,gen:5,shortDesc:"If holder is hit by a contact move, the attacker loses 1/6 of its max HP.",desc:"If holder is hit by a contact move, the attacker loses 1/6 of its max HP."},
roomservice:{name:"Room Service",spritenum:717,fling:{basePower:100},onSwitchInPriority:-1,boosts:{spe:-1},num:1122,gen:8,shortDesc:"If Trick Room is active, the holder's Speed is lowered by 1 stage. Single use.",desc:"If Trick Room is active, the holder's Speed is lowered by 1 stage. Single use."},
rootfossil:{name:"Root Fossil",spritenum:418,fling:{basePower:100},num:99,gen:3,isNonstandard:"Past",shortDesc:"Can be revived into Lileep.",desc:"Can be revived into Lileep."},
roseincense:{name:"Rose Incense",spritenum:419,fling:{basePower:10},onBasePowerPriority:15,num:318,gen:4,isNonstandard:"Past",shortDesc:"Holder's Grass-type attacks have 1.2x power.",desc:"Holder's Grass-type attacks have 1.2x power."},
roseliberry:{name:"Roseli Berry",spritenum:603,isBerry:true,naturalGift:{basePower:80,type:"Fairy"},num:686,gen:6,shortDesc:"Halves damage taken from a supereffective Fairy-type attack. Single use.",desc:"Halves damage taken from a supereffective Fairy-type attack. Single use."},
rowapberry:{name:"Rowap Berry",spritenum:420,isBerry:true,naturalGift:{basePower:100,type:"Dark"},num:212,gen:4,shortDesc:"If holder is hit by a special move, attacker loses 1/8 of its max HP. Single use.",desc:"If holder is hit by a special move, attacker loses 1/8 of its max HP. Single use."},
rubydiancite:{name:"Ruby Diancite",spritenum:624,megaStone:{"Diancie-Ruby":"Diancie-Ruby-Mega"},itemUser:["Diancie-Ruby"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-24,gen:6,shortDesc:"If held by a Diancie-Ruby, this item allows it to Mega Evolve in battle.",desc:"If held by a Diancie-Ruby, this item allows it to Mega Evolve in battle."},
rustedshield:{name:"Rusted Shield",spritenum:699,itemUser:["Zamazenta-Crowned"],num:1104,gen:8,shortDesc:"If held by a Zamazenta, this item changes its forme to Crowned Shield.",desc:"If held by a Zamazenta, this item changes its forme to Crowned Shield."},
rustedsword:{name:"Rusted Sword",spritenum:698,itemUser:["Zacian-Crowned"],num:1103,gen:8,shortDesc:"If held by a Zacian, this item changes its forme to Crowned Sword.",desc:"If held by a Zacian, this item changes its forme to Crowned Sword."},
sablenite:{name:"Sablenite",spritenum:614,megaStone:{Sableye:"Sableye-Mega"},itemUser:["Sableye"],num:754,gen:6,isNonstandard:"Past",shortDesc:"If held by a Sableye, this item allows it to Mega Evolve in battle.",desc:"If held by a Sableye, this item allows it to Mega Evolve in battle."},
sachet:{name:"Sachet",spritenum:691,fling:{basePower:80},num:647,gen:6,isNonstandard:"Past",shortDesc:"Evolves Spritzee into Aromatisse when traded.",desc:"Evolves Spritzee into Aromatisse when traded."},
safariball:{name:"Safari Ball",spritenum:425,num:5,gen:1,isPokeball:true,shortDesc:"A special Poke Ball that is used only in the Safari Zone and Great Marsh.",desc:"A special Poke Ball that is used only in the Safari Zone and Great Marsh."},
safetygoggles:{name:"Safety Goggles",spritenum:604,fling:{basePower:80},num:650,gen:6,shortDesc:"Holder is immune to powder moves and damage from Sandstorm or Hail.",desc:"Holder is immune to powder moves and damage from Sandstorm or Hail."},
sailfossil:{name:"Sail Fossil",spritenum:695,fling:{basePower:100},num:711,gen:6,isNonstandard:"Past",shortDesc:"Can be revived into Amaura.",desc:"Can be revived into Amaura."},
salacberry:{name:"Salac Berry",spritenum:426,isBerry:true,naturalGift:{basePower:100,type:"Fighting"},num:203,gen:3,shortDesc:"Raises holder's Speed by 1 stage when at 1/4 max HP or less. Single use.",desc:"Raises holder's Speed by 1 stage when at 1/4 max HP or less. Single use."},
salamencite:{name:"Salamencite",spritenum:627,megaStone:{Salamence:"Salamence-Mega"},itemUser:["Salamence"],num:769,gen:6,isNonstandard:"Past",shortDesc:"If held by a Salamence, this item allows it to Mega Evolve in battle.",desc:"If held by a Salamence, this item allows it to Mega Evolve in battle."},
sapphirediancite:{name:"Sapphire Diancite",spritenum:624,megaStone:{"Diancie-Sapphire":"Diancie-Sapphire-Mega"},itemUser:["Diancie-Sapphire"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:-25,gen:6,shortDesc:"If held by a Diancie-Sapphire, this item allows it to Mega Evolve in battle.",desc:"If held by a Diancie-Sapphire, this item allows it to Mega Evolve in battle."},
sceptilite:{name:"Sceptilite",spritenum:613,megaStone:{Sceptile:"Sceptile-Mega"},itemUser:["Sceptile"],num:753,gen:6,isNonstandard:"Past",shortDesc:"If held by a Sceptile, this item allows it to Mega Evolve in battle.",desc:"If held by a Sceptile, this item allows it to Mega Evolve in battle."},
scizorite:{name:"Scizorite",spritenum:605,megaStone:{Scizor:"Scizor-Mega"},itemUser:["Scizor"],num:670,gen:6,isNonstandard:"Past",shortDesc:"If held by a Scizor, this item allows it to Mega Evolve in battle.",desc:"If held by a Scizor, this item allows it to Mega Evolve in battle."},
scolipite:{name:"Scolipite",spritenum:554,megaStone:{Scolipede:"Scolipede-Mega"},itemUser:["Scolipede"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2571,gen:9,shortDesc:"If held by a Scolipede, this item allows it to Mega Evolve in battle.",desc:"If held by a Scolipede, this item allows it to Mega Evolve in battle."},
scopelens:{name:"Scope Lens",spritenum:429,fling:{basePower:30},num:232,gen:2,shortDesc:"Holder's critical hit ratio is raised by 1 stage.",desc:"Holder's critical hit ratio is raised by 1 stage."},
scovillainite:{name:"Scovillainite",spritenum:0,megaStone:{Scovillain:"Scovillain-Mega"},itemUser:["Scovillain"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2647,gen:9},
scraftinite:{name:"Scraftinite",spritenum:555,megaStone:{Scrafty:"Scrafty-Mega"},itemUser:["Scrafty"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2572,gen:9,shortDesc:"If held by a Scrafty, this item allows it to Mega Evolve in battle.",desc:"If held by a Scrafty, this item allows it to Mega Evolve in battle."},
seaincense:{name:"Sea Incense",spritenum:430,fling:{basePower:10},onBasePowerPriority:15,num:254,gen:3,isNonstandard:"Past",shortDesc:"Holder's Water-type attacks have 1.2x power.",desc:"Holder's Water-type attacks have 1.2x power."},
shadowcrestmask:{name:"Shadowcrest Mask",spritenum:758,fling:{basePower:60},onBasePowerPriority:15,onBasePower(basePower, user, target, move) {
            if (user.baseSpecies.name.startsWith("Ogerpon-Shadowcrest")) {
                return this.chainModify([4915, 4096]);
            }
        },onTakeItem(item, source) {
            if (source.baseSpecies.baseSpecies === "Ogerpon")
                return false;
            return true;
        },forcedForme:"Ogerpon-Shadowcrest",itemUser:["Ogerpon-Shadowcrest"],num:2409,gen:9,shortDesc:"Ogerpon-Shadowcrest: Attacks has 1.2x power; Terrastalize to gain Embody Aspect.",desc:"Ogerpon-Shadowcrest: Attacks has 1.2x power; Terrastalize to gain Embody Aspect."},
sharpbeak:{name:"Sharp Beak",spritenum:436,fling:{basePower:50},onBasePowerPriority:15,num:244,gen:2,shortDesc:"Holder's Flying-type attacks have 1.2x power.",desc:"Holder's Flying-type attacks have 1.2x power."},
sharpedonite:{name:"Sharpedonite",spritenum:619,megaStone:{Sharpedo:"Sharpedo-Mega"},itemUser:["Sharpedo"],num:759,gen:6,isNonstandard:"Past",shortDesc:"If held by a Sharpedo, this item allows it to Mega Evolve in battle.",desc:"If held by a Sharpedo, this item allows it to Mega Evolve in battle."},
shedshell:{name:"Shed Shell",spritenum:437,fling:{basePower:10},onTrapPokemonPriority:-10,onMaybeTrapPokemonPriority:-10,num:295,gen:4,shortDesc:"Holder cannot be prevented from choosing to switch out by any effect.",desc:"Holder cannot be prevented from choosing to switch out by any effect."},
shellbell:{name:"Shell Bell",spritenum:438,fling:{basePower:30},onAfterMoveSecondarySelfPriority:-1,num:253,gen:3,shortDesc:"After an attack, holder gains 1/8 of the damage in HP dealt to other Pokemon.",desc:"After an attack, holder gains 1/8 of the damage in HP dealt to other Pokemon."},
shinystone:{name:"Shiny Stone",spritenum:439,fling:{basePower:80},num:107,gen:4,desc:"Evolves Togetic into Togekiss, Roselia into Roserade, Minccino into Cinccino, and Floette into Florges when used.",shortDesc:"Evolves certain species of Pokemon when used."},
shockdrive:{name:"Shock Drive",spritenum:442,onDrive:"Electric",forcedForme:"Genesect-Shock",itemUser:["Genesect-Shock"],num:117,gen:5,isNonstandard:"Past",shortDesc:"Holder's Techno Blast is Electric type.",desc:"Holder's Techno Blast is Electric type."},
shucaberry:{name:"Shuca Berry",spritenum:443,isBerry:true,naturalGift:{basePower:80,type:"Ground"},num:191,gen:4,shortDesc:"Halves damage taken from a supereffective Ground-type attack. Single use.",desc:"Halves damage taken from a supereffective Ground-type attack. Single use."},
silkscarf:{name:"Silk Scarf",spritenum:444,fling:{basePower:10},onBasePowerPriority:15,num:251,gen:3,shortDesc:"Holder's Normal-type attacks have 1.2x power.",desc:"Holder's Normal-type attacks have 1.2x power."},
silverpowder:{name:"Silver Powder",spritenum:447,fling:{basePower:10},onBasePowerPriority:15,num:222,gen:2,shortDesc:"Holder's Bug-type attacks have 1.2x power.",desc:"Holder's Bug-type attacks have 1.2x power."},
sitrusberry:{name:"Sitrus Berry",spritenum:448,isBerry:true,naturalGift:{basePower:80,type:"Psychic"},num:158,gen:3,shortDesc:"Restores 1/4 max HP when at 1/2 max HP or less. Single use.",desc:"Restores 1/4 max HP when at 1/2 max HP or less. Single use."},
skarmorite:{name:"Skarmorite",spritenum:550,megaStone:{Skarmory:"Skarmory-Mega"},itemUser:["Skarmory"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2565,gen:9,shortDesc:"If held by a Skarmory, this item allows it to Mega Evolve in battle.",desc:"If held by a Skarmory, this item allows it to Mega Evolve in battle."},
skullfossil:{name:"Skull Fossil",spritenum:449,fling:{basePower:100},num:105,gen:4,isNonstandard:"Past",shortDesc:"Can be revived into Cranidos.",desc:"Can be revived into Cranidos."},
skyplate:{name:"Sky Plate",spritenum:450,onPlate:"Flying",onBasePowerPriority:15,forcedForme:"Arceus-Flying",num:306,gen:4,shortDesc:"Holder's Flying-type attacks have 1.2x power. Judgment is Flying type.",desc:"Holder's Flying-type attacks have 1.2x power. Judgment is Flying type."},
slowbronite:{name:"Slowbronite",spritenum:620,megaStone:{Slowbro:"Slowbro-Mega"},itemUser:["Slowbro"],num:760,gen:6,isNonstandard:"Past",shortDesc:"If held by a Slowbro, this item allows it to Mega Evolve in battle.",desc:"If held by a Slowbro, this item allows it to Mega Evolve in battle."},
smoothrock:{name:"Smooth Rock",spritenum:453,fling:{basePower:10},num:283,gen:4,shortDesc:"Holder's use of Sandstorm lasts 8 turns instead of 5.",desc:"Holder's use of Sandstorm lasts 8 turns instead of 5."},
snorliumz:{name:"Snorlium Z",spritenum:656,onTakeItem:false,zMove:"Pulverizing Pancake",zMoveFrom:"Giga Impact",itemUser:["Snorlax"],num:804,gen:7,isNonstandard:"Past",shortDesc:"If held by a Snorlax with Giga Impact, it can use Pulverizing Pancake.",desc:"If held by a Snorlax with Giga Impact, it can use Pulverizing Pancake."},
snowball:{name:"Snowball",spritenum:606,fling:{basePower:30},boosts:{atk:1},num:649,gen:6,shortDesc:"Raises holder's Attack by 1 if hit by an Ice-type attack. Single use.",desc:"Raises holder's Attack by 1 if hit by an Ice-type attack. Single use."},
softsand:{name:"Soft Sand",spritenum:456,fling:{basePower:10},onBasePowerPriority:15,num:237,gen:2,shortDesc:"Holder's Ground-type attacks have 1.2x power.",desc:"Holder's Ground-type attacks have 1.2x power."},
solganiumz:{name:"Solganium Z",spritenum:685,onTakeItem:false,zMove:"Searing Sunraze Smash",zMoveFrom:"Sunsteel Strike",itemUser:["Solgaleo","Necrozma-Dusk-Mane"],num:921,gen:7,isNonstandard:"Past",shortDesc:"Solgaleo or Dusk Mane Necrozma with Sunsteel Strike can use a special Z-Move.",desc:"Solgaleo or Dusk Mane Necrozma with Sunsteel Strike can use a special Z-Move."},
souldew:{name:"Soul Dew",spritenum:459,fling:{basePower:30},onBasePowerPriority:15,itemUser:["Latios","Latias"],num:225,gen:3,shortDesc:"If held by a Latias/Latios, its Dragon- and Psychic-type moves have 1.2x power.",desc:"If held by a Latias/Latios, its Dragon- and Psychic-type moves have 1.2x power."},
spelltag:{name:"Spell Tag",spritenum:461,fling:{basePower:30},onBasePowerPriority:15,num:247,gen:2,shortDesc:"Holder's Ghost-type attacks have 1.2x power.",desc:"Holder's Ghost-type attacks have 1.2x power."},
spelonberry:{name:"Spelon Berry",spritenum:462,isBerry:true,naturalGift:{basePower:90,type:"Dark"},onEat:false,num:179,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
splashplate:{name:"Splash Plate",spritenum:463,onPlate:"Water",onBasePowerPriority:15,forcedForme:"Arceus-Water",num:299,gen:4,shortDesc:"Holder's Water-type attacks have 1.2x power. Judgment is Water type.",desc:"Holder's Water-type attacks have 1.2x power. Judgment is Water type."},
spookyplate:{name:"Spooky Plate",spritenum:464,onPlate:"Ghost",onBasePowerPriority:15,forcedForme:"Arceus-Ghost",num:310,gen:4,shortDesc:"Holder's Ghost-type attacks have 1.2x power. Judgment is Ghost type.",desc:"Holder's Ghost-type attacks have 1.2x power. Judgment is Ghost type."},
sportball:{name:"Sport Ball",spritenum:465,num:499,gen:2,isPokeball:true,shortDesc:"A special Poke Ball for the Bug-Catching Contest.",desc:"A special Poke Ball for the Bug-Catching Contest."},
staraptite:{name:"Staraptite",spritenum:0,megaStone:{Staraptor:"Staraptor-Mega"},itemUser:["Staraptor"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2639,gen:9},
starfberry:{name:"Starf Berry",spritenum:472,isBerry:true,naturalGift:{basePower:100,type:"Psychic"},num:207,gen:3,shortDesc:"Raises a random stat by 2 when at 1/4 max HP or less (not acc/eva). Single use.",desc:"Raises a random stat by 2 when at 1/4 max HP or less (not acc/eva). Single use."},
starminite:{name:"Starminite",spritenum:546,megaStone:{Starmie:"Starmie-Mega"},itemUser:["Starmie"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2561,gen:9,shortDesc:"If held by a Starmie, this item allows it to Mega Evolve in battle.",desc:"If held by a Starmie, this item allows it to Mega Evolve in battle."},
starsweet:{name:"Star Sweet",spritenum:709,fling:{basePower:10},num:1114,gen:8,shortDesc:"Evolves Milcery into Alcremie when held and spun around.",desc:"Evolves Milcery into Alcremie when held and spun around."},
steelgem:{name:"Steel Gem",spritenum:473,isGem:true,num:563,gen:5,shortDesc:"Holder's first successful Steel-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Steel-type attack will have 1.3x power. Single use."},
steeliumz:{name:"Steelium Z",spritenum:647,onPlate:"Steel",onTakeItem:false,zMove:true,zMoveType:"Steel",forcedForme:"Arceus-Steel",num:792,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Steel move, this item allows it to use a Steel Z-Move.",desc:"If holder has a Steel move, this item allows it to use a Steel Z-Move."},
steelixite:{name:"Steelixite",spritenum:621,megaStone:{Steelix:"Steelix-Mega"},itemUser:["Steelix"],num:761,gen:6,isNonstandard:"Past",shortDesc:"If held by a Steelix, this item allows it to Mega Evolve in battle.",desc:"If held by a Steelix, this item allows it to Mega Evolve in battle."},
steelmemory:{name:"Steel Memory",spritenum:675,onMemory:"Steel",forcedForme:"Silvally-Steel",itemUser:["Silvally-Steel"],num:911,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Steel type.",desc:"Holder's Multi-Attack is Steel type."},
stick:{name:"Stick",fling:{basePower:60},spritenum:475,itemUser:["Farfetch’d"],num:259,gen:2,isNonstandard:"Past",shortDesc:"If held by a Farfetch’d, its critical hit ratio is raised by 2 stages.",desc:"If held by a Farfetch’d, its critical hit ratio is raised by 2 stages."},
stickybarb:{name:"Sticky Barb",spritenum:476,fling:{basePower:80},onResidualOrder:28,onResidualSubOrder:3,num:288,gen:4,shortDesc:"Each turn, holder loses 1/8 max HP. An attacker making contact can receive it.",desc:"Each turn, holder loses 1/8 max HP. An attacker making contact can receive it."},
stoneplate:{name:"Stone Plate",spritenum:477,onPlate:"Rock",onBasePowerPriority:15,forcedForme:"Arceus-Rock",num:309,gen:4,shortDesc:"Holder's Rock-type attacks have 1.2x power. Judgment is Rock type.",desc:"Holder's Rock-type attacks have 1.2x power. Judgment is Rock type."},
stormpeakmask:{name:"Stormpeak Mask",spritenum:758,num:-10,fling:{basePower:60},onBasePowerPriority:15,onBasePower(basePower, user, target, move) {
            if (user.baseSpecies.name.startsWith("Ogerpon-Stormpeak")) {
                return this.chainModify([4915, 4096]);
            }
        },onTakeItem(item, source) {
            if (source.baseSpecies.baseSpecies === "Ogerpon")
                return false;
            return true;
        },forcedForme:"Ogerpon-Stormpeak",itemUser:["Ogerpon-Stormpeak"],shortDesc:"Ogerpon-Stormpeak: Attacks has 1.2x power; Terrastalize to gain Embody Aspect.",desc:"Ogerpon-Stormpeak: Attacks has 1.2x power; Terrastalize to gain Embody Aspect."},
strangeball:{name:"Strange Ball",spritenum:308,num:1785,gen:8,isPokeball:true,isNonstandard:"Unobtainable",shortDesc:"Placeholder if caught in Poke Ball not in current game.",desc:"Placeholder if caught in Poke Ball not in current game."},
strawberrysweet:{name:"Strawberry Sweet",spritenum:704,fling:{basePower:10},num:1109,gen:8,shortDesc:"Evolves Milcery into Alcremie when held and spun around.",desc:"Evolves Milcery into Alcremie when held and spun around."},
sunstone:{name:"Sun Stone",spritenum:480,fling:{basePower:30},num:80,gen:2,desc:"Evolves Gloom into Bellossom, Sunkern into Sunflora, Cottonee into Whimsicott, Petilil into Lilligant, and Helioptile into Heliolisk when used.",shortDesc:"Evolves certain species of Pokemon when used."},
swampertite:{name:"Swampertite",spritenum:612,megaStone:{Swampert:"Swampert-Mega"},itemUser:["Swampert"],num:752,gen:6,isNonstandard:"Past",shortDesc:"If held by a Swampert, this item allows it to Mega Evolve in battle.",desc:"If held by a Swampert, this item allows it to Mega Evolve in battle."},
sweetapple:{name:"Sweet Apple",spritenum:711,fling:{basePower:30},num:1116,gen:8,shortDesc:"Evolves Applin into Appletun when used.",desc:"Evolves Applin into Appletun when used."},
syrupyapple:{name:"Syrupy Apple",spritenum:755,fling:{basePower:30},num:2402,gen:9,shortDesc:"Evolves Applin into Dipplin when used.",desc:"Evolves Applin into Dipplin when used."},
tamatoberry:{name:"Tamato Berry",spritenum:486,isBerry:true,naturalGift:{basePower:90,type:"Psychic"},onEat:false,num:174,gen:3,shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
tangaberry:{name:"Tanga Berry",spritenum:487,isBerry:true,naturalGift:{basePower:80,type:"Bug"},num:194,gen:4,shortDesc:"Halves damage taken from a supereffective Bug-type attack. Single use.",desc:"Halves damage taken from a supereffective Bug-type attack. Single use."},
tangledtimiumz:{name:"Tangledtimium Z",spritenum:635,onTakeItem:false,zMove:"Eon Rift",zMoveFrom:"Timeless Torrent",itemUser:["Tangled Time"],num:-6,shortDesc:"If held by Tangled time with Timeless Torrent, it can use Eon Rift.",desc:"If held by Tangled time with Timeless Torrent, it can use Eon Rift."},
tapuniumz:{name:"Tapunium Z",spritenum:653,onTakeItem:false,zMove:"Guardian of Alola",zMoveFrom:"Nature's Madness",itemUser:["Tapu Koko","Tapu Lele","Tapu Bulu","Tapu Fini"],num:801,gen:7,isNonstandard:"Past",shortDesc:"If held by a Tapu with Nature's Madness, it can use Guardian of Alola.",desc:"If held by a Tapu with Nature's Madness, it can use Guardian of Alola."},
tartapple:{name:"Tart Apple",spritenum:712,fling:{basePower:30},num:1117,gen:8,shortDesc:"Evolves Applin into Flapple when used.",desc:"Evolves Applin into Flapple when used."},
tatsugirinite:{name:"Tatsugirinite",spritenum:0,megaStone:{Tatsugiri:"Tatsugiri-Curly-Mega","Tatsugiri-Droopy":"Tatsugiri-Droopy-Mega","Tatsugiri-Stretchy":"Tatsugiri-Stretchy-Mega"},itemUser:["Tatsugiri","Tatsugiri-Droopy","Tatsugiri-Stretchy"],onTakeItem(item, source) {
            return !item.megaStone || (!item.megaStone[source.baseSpecies.name] &&
                !Object.values(item.megaStone).includes(source.baseSpecies.name));
        },num:2649,gen:9},
terrainextender:{name:"Terrain Extender",spritenum:662,fling:{basePower:60},num:879,gen:7,shortDesc:"Holder's use of Electric/Grassy/Misty/Psychic Terrain lasts 8 turns instead of 5.",desc:"Holder's use of Electric/Grassy/Misty/Psychic Terrain lasts 8 turns instead of 5."},
thickclub:{name:"Thick Club",spritenum:491,fling:{basePower:90},onModifyAtkPriority:1,itemUser:["Marowak","Marowak-Alola","Marowak-Alola-Totem","Cubone"],num:258,gen:2,isNonstandard:"Past",shortDesc:"If held by a Cubone or a Marowak, its Attack is doubled.",desc:"If held by a Cubone or a Marowak, its Attack is doubled."},
thrashdrive:{name:"Thrash Drive",spritenum:143,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2047) ||
                pokemon.baseSpecies.num === 2047) {
                return false;
            }
            return true;
        },onUpdate(pokemon) {
            if ((pokemon.driveused === true)) {
                return;
            }
            else {
                if (pokemon.species.name === "Iron Pilot-Thrash" &&
                    pokemon.hasAbility("quarkdrive") &&
                    !this.field.isTerrain("electricterrain")) {
                    pokemon.addVolatile("quarkdrive");
                    pokemon.driveused = true;
                }
            }
        },onDrive:"Fighting",forcedForme:"Iron Pilot-Thrash",itemUser:["Iron Pilot-Thrash"],num:-18,shortDesc:"Holder's Techno Beam is Fighting type.",desc:"Holder's Techno Beam is Fighting type."},
throatspray:{name:"Throat Spray",spritenum:713,fling:{basePower:30},boosts:{spa:1},num:1118,gen:8,shortDesc:"Raises holder's Special Attack by 1 stage after it uses a sound move. Single use.",desc:"Raises holder's Special Attack by 1 stage after it uses a sound move. Single use."},
thunderstone:{name:"Thunder Stone",spritenum:492,fling:{basePower:30},num:83,gen:1,desc:"Evolves Pikachu into Raichu or Alolan Raichu, Eevee into Jolteon, Eelektrik into Eelektross, and Charjabug into Vikavolt when used.",shortDesc:"Evolves certain species of Pokemon when used."},
timerball:{name:"Timer Ball",spritenum:494,num:10,gen:3,isPokeball:true,shortDesc:"A Poke Ball that becomes better the more turns there are in a battle.",desc:"A Poke Ball that becomes better the more turns there are in a battle."},
toxicorb:{name:"Toxic Orb",spritenum:515,fling:{basePower:30,status:"tox"},onResidualOrder:28,onResidualSubOrder:3,num:272,gen:4,shortDesc:"At the end of every turn, this item attempts to badly poison the holder.",desc:"At the end of every turn, this item attempts to badly poison the holder."},
toxicplate:{name:"Toxic Plate",spritenum:516,onPlate:"Poison",onBasePowerPriority:15,forcedForme:"Arceus-Poison",num:304,gen:4,shortDesc:"Holder's Poison-type attacks have 1.2x power. Judgment is Poison type.",desc:"Holder's Poison-type attacks have 1.2x power. Judgment is Poison type."},
tr00:{name:"TR00",fling:{basePower:10},spritenum:721,num:1130,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Swords Dance. One use.",desc:"Teaches certain Pokemon the move Swords Dance. One use."},
tr01:{name:"TR01",fling:{basePower:85},spritenum:721,num:1131,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Body Slam. One use.",desc:"Teaches certain Pokemon the move Body Slam. One use."},
tr02:{name:"TR02",fling:{basePower:90},spritenum:730,num:1132,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Flamethrower. One use.",desc:"Teaches certain Pokemon the move Flamethrower. One use."},
tr03:{name:"TR03",fling:{basePower:110},spritenum:731,num:1133,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Hydro Pump. One use.",desc:"Teaches certain Pokemon the move Hydro Pump. One use."},
tr04:{name:"TR04",fling:{basePower:90},spritenum:731,num:1134,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Surf. One use.",desc:"Teaches certain Pokemon the move Surf. One use."},
tr05:{name:"TR05",fling:{basePower:90},spritenum:735,num:1135,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Ice Beam. One use.",desc:"Teaches certain Pokemon the move Ice Beam. One use."},
tr06:{name:"TR06",fling:{basePower:110},spritenum:735,num:1136,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Blizzard. One use.",desc:"Teaches certain Pokemon the move Blizzard. One use."},
tr07:{name:"TR07",fling:{basePower:10},spritenum:722,num:1137,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Low Kick. One use.",desc:"Teaches certain Pokemon the move Low Kick. One use."},
tr08:{name:"TR08",fling:{basePower:90},spritenum:733,num:1138,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Thunderbolt. One use.",desc:"Teaches certain Pokemon the move Thunderbolt. One use."},
tr09:{name:"TR09",fling:{basePower:110},spritenum:733,num:1139,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Thunder. One use.",desc:"Teaches certain Pokemon the move Thunder. One use."},
tr10:{name:"TR10",fling:{basePower:100},spritenum:725,num:1140,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Earthquake. One use.",desc:"Teaches certain Pokemon the move Earthquake. One use."},
tr11:{name:"TR11",fling:{basePower:90},spritenum:734,num:1141,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Psychic. One use.",desc:"Teaches certain Pokemon the move Psychic. One use."},
tr12:{name:"TR12",fling:{basePower:10},spritenum:734,num:1142,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Agility. One use.",desc:"Teaches certain Pokemon the move Agility. One use."},
tr13:{name:"TR13",fling:{basePower:10},spritenum:721,num:1143,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Focus Energy. One use.",desc:"Teaches certain Pokemon the move Focus Energy. One use."},
tr14:{name:"TR14",fling:{basePower:10},spritenum:721,num:1144,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Metronome. One use.",desc:"Teaches certain Pokemon the move Metronome. One use."},
tr15:{name:"TR15",fling:{basePower:110},spritenum:730,num:1145,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Fire Blast. One use.",desc:"Teaches certain Pokemon the move Fire Blast. One use."},
tr16:{name:"TR16",fling:{basePower:80},spritenum:731,num:1146,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Waterfall. One use.",desc:"Teaches certain Pokemon the move Waterfall. One use."},
tr17:{name:"TR17",fling:{basePower:10},spritenum:734,num:1147,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Amnesia. One use.",desc:"Teaches certain Pokemon the move Amnesia. One use."},
tr18:{name:"TR18",fling:{basePower:80},spritenum:727,num:1148,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Leech Life. One use.",desc:"Teaches certain Pokemon the move Leech Life. One use."},
tr19:{name:"TR19",fling:{basePower:80},spritenum:721,num:1149,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Tri Attack. One use.",desc:"Teaches certain Pokemon the move Tri Attack. One use."},
tr20:{name:"TR20",fling:{basePower:10},spritenum:721,num:1150,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Substitute. One use.",desc:"Teaches certain Pokemon the move Substitute. One use."},
tr21:{name:"TR21",fling:{basePower:10},spritenum:722,num:1151,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Reversal. One use.",desc:"Teaches certain Pokemon the move Reversal. One use."},
tr22:{name:"TR22",fling:{basePower:90},spritenum:724,num:1152,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Sludge Bomb. One use.",desc:"Teaches certain Pokemon the move Sludge Bomb. One use."},
tr23:{name:"TR23",fling:{basePower:10},spritenum:725,num:1153,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Spikes. One use.",desc:"Teaches certain Pokemon the move Spikes. One use."},
tr24:{name:"TR24",fling:{basePower:120},spritenum:736,num:1154,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Outrage. One use.",desc:"Teaches certain Pokemon the move Outrage. One use."},
tr25:{name:"TR25",fling:{basePower:80},spritenum:734,num:1155,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Psyshock. One use.",desc:"Teaches certain Pokemon the move Psyshock. One use."},
tr26:{name:"TR26",fling:{basePower:10},spritenum:721,num:1156,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Endure. One use.",desc:"Teaches certain Pokemon the move Endure. One use."},
tr27:{name:"TR27",fling:{basePower:10},spritenum:721,num:1157,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Sleep Talk. One use.",desc:"Teaches certain Pokemon the move Sleep Talk. One use."},
tr28:{name:"TR28",fling:{basePower:120},spritenum:727,num:1158,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Megahorn. One use.",desc:"Teaches certain Pokemon the move Megahorn. One use."},
tr29:{name:"TR29",fling:{basePower:10},spritenum:721,num:1159,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Baton Pass. One use.",desc:"Teaches certain Pokemon the move Baton Pass. One use."},
tr30:{name:"TR30",fling:{basePower:10},spritenum:721,num:1160,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Encore. One use.",desc:"Teaches certain Pokemon the move Encore. One use."},
tr31:{name:"TR31",fling:{basePower:100},spritenum:729,num:1161,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Iron Tail. One use.",desc:"Teaches certain Pokemon the move Iron Tail. One use."},
tr32:{name:"TR32",fling:{basePower:80},spritenum:737,num:1162,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Crunch. One use.",desc:"Teaches certain Pokemon the move Crunch. One use."},
tr33:{name:"TR33",fling:{basePower:80},spritenum:728,num:1163,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Shadow Ball. One use.",desc:"Teaches certain Pokemon the move Shadow Ball. One use."},
tr34:{name:"TR34",fling:{basePower:120},spritenum:734,num:1164,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Future Sight. One use.",desc:"Teaches certain Pokemon the move Future Sight. One use."},
tr35:{name:"TR35",fling:{basePower:90},spritenum:721,num:1165,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Uproar. One use.",desc:"Teaches certain Pokemon the move Uproar. One use."},
tr36:{name:"TR36",fling:{basePower:95},spritenum:730,num:1166,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Heat Wave. One use.",desc:"Teaches certain Pokemon the move Heat Wave. One use."},
tr37:{name:"TR37",fling:{basePower:10},spritenum:737,num:1167,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Taunt. One use.",desc:"Teaches certain Pokemon the move Taunt. One use."},
tr38:{name:"TR38",fling:{basePower:10},spritenum:734,num:1168,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Trick. One use.",desc:"Teaches certain Pokemon the move Trick. One use."},
tr39:{name:"TR39",fling:{basePower:120},spritenum:722,num:1169,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Superpower. One use.",desc:"Teaches certain Pokemon the move Superpower. One use."},
tr40:{name:"TR40",fling:{basePower:10},spritenum:734,num:1170,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Skill Swap. One use.",desc:"Teaches certain Pokemon the move Skill Swap. One use."},
tr41:{name:"TR41",fling:{basePower:85},spritenum:730,num:1171,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Blaze Kick. One use.",desc:"Teaches certain Pokemon the move Blaze Kick. One use."},
tr42:{name:"TR42",fling:{basePower:90},spritenum:721,num:1172,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Hyper Voice. One use.",desc:"Teaches certain Pokemon the move Hyper Voice. One use."},
tr43:{name:"TR43",fling:{basePower:130},spritenum:730,num:1173,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Overheat. One use.",desc:"Teaches certain Pokemon the move Overheat. One use."},
tr44:{name:"TR44",fling:{basePower:10},spritenum:734,num:1174,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Cosmic Power. One use.",desc:"Teaches certain Pokemon the move Cosmic Power. One use."},
tr45:{name:"TR45",fling:{basePower:90},spritenum:731,num:1175,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Muddy Water. One use.",desc:"Teaches certain Pokemon the move Muddy Water. One use."},
tr46:{name:"TR46",fling:{basePower:10},spritenum:729,num:1176,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Iron Defense. One use.",desc:"Teaches certain Pokemon the move Iron Defense. One use."},
tr47:{name:"TR47",fling:{basePower:80},spritenum:736,num:1177,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Dragon Claw. One use.",desc:"Teaches certain Pokemon the move Dragon Claw. One use."},
tr48:{name:"TR48",fling:{basePower:10},spritenum:722,num:1178,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Bulk Up. One use.",desc:"Teaches certain Pokemon the move Bulk Up. One use."},
tr49:{name:"TR49",fling:{basePower:10},spritenum:734,num:1179,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Calm Mind. One use.",desc:"Teaches certain Pokemon the move Calm Mind. One use."},
tr50:{name:"TR50",fling:{basePower:90},spritenum:732,num:1180,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Leaf Blade. One use.",desc:"Teaches certain Pokemon the move Leaf Blade. One use."},
tr51:{name:"TR51",fling:{basePower:10},spritenum:736,num:1181,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Dragon Dance. One use.",desc:"Teaches certain Pokemon the move Dragon Dance. One use."},
tr52:{name:"TR52",fling:{basePower:10},spritenum:729,num:1182,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Gyro Ball. One use.",desc:"Teaches certain Pokemon the move Gyro Ball. One use."},
tr53:{name:"TR53",fling:{basePower:120},spritenum:722,num:1183,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Close Combat. One use.",desc:"Teaches certain Pokemon the move Close Combat. One use."},
tr54:{name:"TR54",fling:{basePower:10},spritenum:724,num:1184,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Toxic Spikes. One use.",desc:"Teaches certain Pokemon the move Toxic Spikes. One use."},
tr55:{name:"TR55",fling:{basePower:120},spritenum:730,num:1185,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Flare Blitz. One use.",desc:"Teaches certain Pokemon the move Flare Blitz. One use."},
tr56:{name:"TR56",fling:{basePower:80},spritenum:722,num:1186,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Aura Sphere. One use.",desc:"Teaches certain Pokemon the move Aura Sphere. One use."},
tr57:{name:"TR57",fling:{basePower:80},spritenum:724,num:1187,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Poison Jab. One use.",desc:"Teaches certain Pokemon the move Poison Jab. One use."},
tr58:{name:"TR58",fling:{basePower:80},spritenum:737,num:1188,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Dark Pulse. One use.",desc:"Teaches certain Pokemon the move Dark Pulse. One use."},
tr59:{name:"TR59",fling:{basePower:80},spritenum:732,num:1189,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Seed Bomb. One use.",desc:"Teaches certain Pokemon the move Seed Bomb. One use."},
tr60:{name:"TR60",fling:{basePower:80},spritenum:727,num:1190,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move X-Scissor. One use.",desc:"Teaches certain Pokemon the move X-Scissor. One use."},
tr61:{name:"TR61",fling:{basePower:90},spritenum:727,num:1191,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Bug Buzz. One use.",desc:"Teaches certain Pokemon the move Bug Buzz. One use."},
tr62:{name:"TR62",fling:{basePower:85},spritenum:736,num:1192,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Dragon Pulse. One use.",desc:"Teaches certain Pokemon the move Dragon Pulse. One use."},
tr63:{name:"TR63",fling:{basePower:80},spritenum:726,num:1193,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Power Gem. One use.",desc:"Teaches certain Pokemon the move Power Gem. One use."},
tr64:{name:"TR64",fling:{basePower:120},spritenum:722,num:1194,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Focus Blast. One use.",desc:"Teaches certain Pokemon the move Focus Blast. One use."},
tr65:{name:"TR65",fling:{basePower:90},spritenum:732,num:1195,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Energy Ball. One use.",desc:"Teaches certain Pokemon the move Energy Ball. One use."},
tr66:{name:"TR66",fling:{basePower:120},spritenum:723,num:1196,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Brave Bird. One use.",desc:"Teaches certain Pokemon the move Brave Bird. One use."},
tr67:{name:"TR67",fling:{basePower:90},spritenum:725,num:1197,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Earth Power. One use.",desc:"Teaches certain Pokemon the move Earth Power. One use."},
tr68:{name:"TR68",fling:{basePower:10},spritenum:737,num:1198,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Nasty Plot. One use.",desc:"Teaches certain Pokemon the move Nasty Plot. One use."},
tr69:{name:"TR69",fling:{basePower:80},spritenum:734,num:1199,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Zen Headbutt. One use.",desc:"Teaches certain Pokemon the move Zen Headbutt. One use."},
tr70:{name:"TR70",fling:{basePower:80},spritenum:729,num:1200,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Flash Cannon. One use.",desc:"Teaches certain Pokemon the move Flash Cannon. One use."},
tr71:{name:"TR71",fling:{basePower:130},spritenum:732,num:1201,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Leaf Storm. One use.",desc:"Teaches certain Pokemon the move Leaf Storm. One use."},
tr72:{name:"TR72",fling:{basePower:120},spritenum:732,num:1202,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Power Whip. One use.",desc:"Teaches certain Pokemon the move Power Whip. One use."},
tr73:{name:"TR73",fling:{basePower:120},spritenum:724,num:1203,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Gunk Shot. One use.",desc:"Teaches certain Pokemon the move Gunk Shot. One use."},
tr74:{name:"TR74",fling:{basePower:80},spritenum:729,num:1204,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Iron Head. One use.",desc:"Teaches certain Pokemon the move Iron Head. One use."},
tr75:{name:"TR75",fling:{basePower:100},spritenum:726,num:1205,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Stone Edge. One use.",desc:"Teaches certain Pokemon the move Stone Edge. One use."},
tr76:{name:"TR76",fling:{basePower:10},spritenum:726,num:1206,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Stealth Rock. One use.",desc:"Teaches certain Pokemon the move Stealth Rock. One use."},
tr77:{name:"TR77",fling:{basePower:10},spritenum:732,num:1207,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Grass Knot. One use.",desc:"Teaches certain Pokemon the move Grass Knot. One use."},
tr78:{name:"TR78",fling:{basePower:95},spritenum:724,num:1208,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Sludge Wave. One use.",desc:"Teaches certain Pokemon the move Sludge Wave. One use."},
tr79:{name:"TR79",fling:{basePower:10},spritenum:729,num:1209,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Heavy Slam. One use.",desc:"Teaches certain Pokemon the move Heavy Slam. One use."},
tr80:{name:"TR80",fling:{basePower:10},spritenum:733,num:1210,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Electro Ball. One use.",desc:"Teaches certain Pokemon the move Electro Ball. One use."},
tr81:{name:"TR81",fling:{basePower:95},spritenum:737,num:1211,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Foul Play. One use.",desc:"Teaches certain Pokemon the move Foul Play. One use."},
tr82:{name:"TR82",fling:{basePower:20},spritenum:734,num:1212,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Stored Power. One use.",desc:"Teaches certain Pokemon the move Stored Power. One use."},
tr83:{name:"TR83",fling:{basePower:10},spritenum:734,num:1213,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Ally Switch. One use.",desc:"Teaches certain Pokemon the move Ally Switch. One use."},
tr84:{name:"TR84",fling:{basePower:80},spritenum:731,num:1214,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Scald. One use.",desc:"Teaches certain Pokemon the move Scald. One use."},
tr85:{name:"TR85",fling:{basePower:10},spritenum:721,num:1215,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Work Up. One use.",desc:"Teaches certain Pokemon the move Work Up. One use."},
tr86:{name:"TR86",fling:{basePower:90},spritenum:733,num:1216,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Wild Charge. One use.",desc:"Teaches certain Pokemon the move Wild Charge. One use."},
tr87:{name:"TR87",fling:{basePower:80},spritenum:725,num:1217,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Drill Run. One use.",desc:"Teaches certain Pokemon the move Drill Run. One use."},
tr88:{name:"TR88",fling:{basePower:10},spritenum:730,num:1218,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Heat Crash. One use.",desc:"Teaches certain Pokemon the move Heat Crash. One use."},
tr89:{name:"TR89",fling:{basePower:110},spritenum:723,num:1219,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Hurricane. One use.",desc:"Teaches certain Pokemon the move Hurricane. One use."},
tr90:{name:"TR90",fling:{basePower:90},spritenum:738,num:1220,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Play Rough. One use.",desc:"Teaches certain Pokemon the move Play Rough. One use."},
tr91:{name:"TR91",fling:{basePower:10},spritenum:724,num:1221,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Venom Drench. One use.",desc:"Teaches certain Pokemon the move Venom Drench. One use."},
tr92:{name:"TR92",fling:{basePower:80},spritenum:738,num:1222,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Dazzling Gleam. One use.",desc:"Teaches certain Pokemon the move Dazzling Gleam. One use."},
tr93:{name:"TR93",fling:{basePower:85},spritenum:737,num:1223,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Darkest Lariat. One use.",desc:"Teaches certain Pokemon the move Darkest Lariat. One use."},
tr94:{name:"TR94",fling:{basePower:95},spritenum:725,num:1224,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move High Horsepower. One use.",desc:"Teaches certain Pokemon the move High Horsepower. One use."},
tr95:{name:"TR95",fling:{basePower:80},spritenum:737,num:1225,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Throat Chop. One use.",desc:"Teaches certain Pokemon the move Throat Chop. One use."},
tr96:{name:"TR96",fling:{basePower:90},spritenum:727,num:1226,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Pollen Puff. One use.",desc:"Teaches certain Pokemon the move Pollen Puff. One use."},
tr97:{name:"TR97",fling:{basePower:85},spritenum:734,num:1227,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Psychic Fangs. One use.",desc:"Teaches certain Pokemon the move Psychic Fangs. One use."},
tr98:{name:"TR98",fling:{basePower:85},spritenum:731,num:1228,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Liquidation. One use.",desc:"Teaches certain Pokemon the move Liquidation. One use."},
tr99:{name:"TR99",fling:{basePower:80},spritenum:722,num:1229,gen:8,isNonstandard:"Past",shortDesc:"Teaches certain Pokemon the move Body Press. One use.",desc:"Teaches certain Pokemon the move Body Press. One use."},
twistedspoon:{name:"Twisted Spoon",spritenum:520,fling:{basePower:30},onBasePowerPriority:15,num:248,gen:2,shortDesc:"Holder's Psychic-type attacks have 1.2x power.",desc:"Holder's Psychic-type attacks have 1.2x power."},
tyranitarite:{name:"Tyranitarite",spritenum:607,megaStone:{Tyranitar:"Tyranitar-Mega"},itemUser:["Tyranitar"],num:669,gen:6,isNonstandard:"Past",shortDesc:"If held by a Tyranitar, this item allows it to Mega Evolve in battle.",desc:"If held by a Tyranitar, this item allows it to Mega Evolve in battle."},
ultraball:{name:"Ultra Ball",spritenum:521,num:2,gen:1,isPokeball:true,shortDesc:"An ultra-performance Ball that provides a higher catch rate than a Great Ball.",desc:"An ultra-performance Ball that provides a higher catch rate than a Great Ball."},
ultraglimmoriumz:{name:"Ultraglimmorium Z",spritenum:641,onTakeItem:false,zMove:"Wormhole Pillar",zMoveFrom:"Hyperspace Hole",itemUser:["Glimmora-Ultra"],num:-45,shortDesc:"If held by Glimmora-Ultra with Hyperspace Hole, lets it use Wormhole Pillar.",desc:"If held by Glimmora-Ultra with Hyperspace Hole, lets it use Wormhole Pillar."},
ultrahydrappliumz:{name:"Ultrahydrapplium Z",spritenum:635,onTakeItem:false,zMove:"Capricious Syrup Cannonade",zMoveFrom:"Syrup Bomb",itemUser:["Hydrapple-Ultra"],num:-44,shortDesc:"If held by Hydrapple-Ultra with Syrup Bomb, lets it use Capricious Syrup Cannonade.",desc:"If held by Hydrapple-Ultra with Syrup Bomb, lets it use Capricious Syrup Cannonade."},
ultranecroziumz:{name:"Ultranecrozium Z",spritenum:687,onTakeItem:false,zMove:"Light That Burns the Sky",zMoveFrom:"Photon Geyser",itemUser:["Necrozma-Ultra"],num:923,gen:7,isNonstandard:"Past",shortDesc:"Dusk Mane/Dawn Wings Necrozma: Ultra Burst, then Z-Move w/ Photon Geyser.",desc:"Dusk Mane/Dawn Wings Necrozma: Ultra Burst, then Z-Move w/ Photon Geyser."},
unremarkableteacup:{name:"Unremarkable Teacup",spritenum:756,fling:{basePower:80},num:2403,gen:9,shortDesc:"Evolves Poltchageist into Sinistcha when used.",desc:"Evolves Poltchageist into Sinistcha when used."},
upgrade:{name:"Up-Grade",spritenum:523,fling:{basePower:30},num:252,gen:2,shortDesc:"Evolves Porygon into Porygon2 when traded.",desc:"Evolves Porygon into Porygon2 when traded."},
utilityumbrella:{name:"Utility Umbrella",spritenum:718,fling:{basePower:60},num:1123,gen:8,desc:"The holder ignores rain- and sun-based effects, including those of its Ability unless it is Orichalcum Pulse or Protosynthesis. Damage and accuracy calculations from attacks used by the holder are affected by rain and sun, but not attacks used against the holder.",shortDesc:"The holder ignores rain- and sun-based effects."},
venusaurite:{name:"Venusaurite",spritenum:608,megaStone:{Venusaur:"Venusaur-Mega"},itemUser:["Venusaur"],num:659,gen:6,isNonstandard:"Past",shortDesc:"If held by a Venusaur, this item allows it to Mega Evolve in battle.",desc:"If held by a Venusaur, this item allows it to Mega Evolve in battle."},
victreebelite:{name:"Victreebelite",spritenum:545,megaStone:{Victreebel:"Victreebel-Mega"},itemUser:["Victreebel"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2560,gen:9,shortDesc:"If held by a Victreebel, this item allows it to Mega Evolve in battle.",desc:"If held by a Victreebel, this item allows it to Mega Evolve in battle."},
wacanberry:{name:"Wacan Berry",spritenum:526,isBerry:true,naturalGift:{basePower:80,type:"Electric"},num:186,gen:4,shortDesc:"Halves damage taken from a supereffective Electric-type attack. Single use.",desc:"Halves damage taken from a supereffective Electric-type attack. Single use."},
watergem:{name:"Water Gem",spritenum:528,isGem:true,num:549,gen:5,shortDesc:"Holder's first successful Water-type attack will have 1.3x power. Single use.",desc:"Holder's first successful Water-type attack will have 1.3x power. Single use."},
wateriumz:{name:"Waterium Z",spritenum:633,onPlate:"Water",onTakeItem:false,zMove:true,zMoveType:"Water",forcedForme:"Arceus-Water",num:778,gen:7,isNonstandard:"Past",shortDesc:"If holder has a Water move, this item allows it to use a Water Z-Move.",desc:"If holder has a Water move, this item allows it to use a Water Z-Move."},
watermemory:{name:"Water Memory",spritenum:677,onMemory:"Water",forcedForme:"Silvally-Water",itemUser:["Silvally-Water"],num:913,gen:7,isNonstandard:"Past",shortDesc:"Holder's Multi-Attack is Water type.",desc:"Holder's Multi-Attack is Water type."},
waterstone:{name:"Water Stone",spritenum:529,fling:{basePower:30},num:84,gen:1,desc:"Evolves Poliwhirl into Poliwrath, Shellder into Cloyster, Staryu into Starmie, Eevee into Vaporeon, Lombre into Ludicolo, and Panpour into Simipour when used.",shortDesc:"Evolves certain species of Pokemon when used."},
watmelberry:{name:"Watmel Berry",spritenum:530,isBerry:true,naturalGift:{basePower:100,type:"Fire"},onEat:false,num:181,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
waveincense:{name:"Wave Incense",spritenum:531,fling:{basePower:10},onBasePowerPriority:15,num:317,gen:4,isNonstandard:"Past",shortDesc:"Holder's Water-type attacks have 1.2x power.",desc:"Holder's Water-type attacks have 1.2x power."},
weaknesspolicy:{name:"Weakness Policy",spritenum:609,fling:{basePower:80},boosts:{atk:2,spa:2},num:639,gen:6,shortDesc:"If holder is hit super effectively, raises Attack, Sp. Atk by 2 stages. Single use.",desc:"If holder is hit super effectively, raises Attack, Sp. Atk by 2 stages. Single use."},
wellspringmask:{name:"Wellspring Mask",spritenum:759,fling:{basePower:60},onBasePowerPriority:15,forcedForme:"Ogerpon-Wellspring",itemUser:["Ogerpon-Wellspring"],num:2407,gen:9,shortDesc:"Ogerpon-Wellspring: 1.2x power attacks; Terastallize to gain Embody Aspect.",desc:"Ogerpon-Wellspring: 1.2x power attacks; Terastallize to gain Embody Aspect."},
wepearberry:{name:"Wepear Berry",spritenum:533,isBerry:true,naturalGift:{basePower:90,type:"Electric"},onEat:false,num:167,gen:3,isNonstandard:"Past",shortDesc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck.",desc:"Cannot be eaten by the holder. No effect when eaten with Bug Bite or Pluck."},
whippeddream:{name:"Whipped Dream",spritenum:692,fling:{basePower:80},num:646,gen:6,isNonstandard:"Past",shortDesc:"Evolves Swirlix into Slurpuff when traded.",desc:"Evolves Swirlix into Slurpuff when traded."},
whiteherb:{name:"White Herb",spritenum:535,fling:{basePower:10},onAnySwitchInPriority:-2,onResidualOrder:29,num:214,gen:3,shortDesc:"Restores all lowered stat stages to 0 when one is less than 0. Single use.",desc:"Restores all lowered stat stages to 0 when one is less than 0. Single use."},
widelens:{name:"Wide Lens",spritenum:537,fling:{basePower:10},onSourceModifyAccuracyPriority:-2,num:265,gen:4,shortDesc:"The accuracy of attacks by the holder is 1.1x.",desc:"The accuracy of attacks by the holder is 1.1x."},
wikiberry:{name:"Wiki Berry",spritenum:538,isBerry:true,naturalGift:{basePower:80,type:"Rock"},num:160,gen:3,shortDesc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -SpA Nature. Single use.",desc:"Restores 1/3 max HP at 1/4 max HP or less; confuses if -SpA Nature. Single use."},
wiseglasses:{name:"Wise Glasses",spritenum:539,fling:{basePower:10},onBasePowerPriority:16,num:267,gen:4,shortDesc:"Holder's special attacks have 1.1x power.",desc:"Holder's special attacks have 1.1x power."},
yacheberry:{name:"Yache Berry",spritenum:567,isBerry:true,naturalGift:{basePower:80,type:"Ice"},num:188,gen:4,shortDesc:"Halves damage taken from a supereffective Ice-type attack. Single use.",desc:"Halves damage taken from a supereffective Ice-type attack. Single use."},
zapplate:{name:"Zap Plate",spritenum:572,onPlate:"Electric",onBasePowerPriority:15,forcedForme:"Arceus-Electric",num:300,gen:4,shortDesc:"Holder's Electric-type attacks have 1.2x power. Judgment is Electric type.",desc:"Holder's Electric-type attacks have 1.2x power. Judgment is Electric type."},
zeraorite:{name:"Zeraorite",spritenum:0,megaStone:{Zeraora:"Zeraora-Mega"},itemUser:["Zeraora"],onTakeItem(item, source) {
            return !item.megaStone?.[source.baseSpecies.baseSpecies];
        },num:2586,gen:9},
zoomlens:{name:"Zoom Lens",spritenum:574,fling:{basePower:10},onSourceModifyAccuracyPriority:-2,num:276,gen:4,shortDesc:"The accuracy of attacks by the holder is 1.2x if it moves after its target.",desc:"The accuracy of attacks by the holder is 1.2x if it moves after its target."},
zygardite:{name:"Zygardite",spritenum:568,megaStone:{"Zygarde-Complete":"Zygarde-Mega"},itemUser:["Zygarde-Complete"],onTakeItem(item, source) {
            return source.baseSpecies.baseSpecies !== 'Zygarde';
        },num:2584,gen:9,shortDesc:"If held by a Zygarde in Complete Forme, this item allows it to Mega Evolve in battle.",desc:"If held by a Zygarde in Complete Forme, this item allows it to Mega Evolve in battle."},
berry:{name:"Berry",spritenum:319,isBerry:true,naturalGift:{basePower:80,type:"Poison"},onResidualOrder:10,num:155,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Restores 10 HP when at 1/2 max HP or less. Single use.",desc:"(Gen 2) Restores 10 HP when at 1/2 max HP or less. Single use."},
berserkgene:{name:"Berserk Gene",spritenum:388,boosts:{atk:2},num:0,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) On switch-in, raises holder's Attack by 2 and confuses it. Single use.",desc:"(Gen 2) On switch-in, raises holder's Attack by 2 and confuses it. Single use."},
bitterberry:{name:"Bitter Berry",spritenum:334,isBerry:true,naturalGift:{basePower:80,type:"Ground"},num:156,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder is cured if it is confused. Single use.",desc:"(Gen 2) Holder is cured if it is confused. Single use."},
burntberry:{name:"Burnt Berry",spritenum:13,isBerry:true,naturalGift:{basePower:80,type:"Ice"},num:153,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder is cured if it is frozen. Single use.",desc:"(Gen 2) Holder is cured if it is frozen. Single use."},
goldberry:{name:"Gold Berry",spritenum:448,isBerry:true,naturalGift:{basePower:80,type:"Psychic"},onResidualOrder:10,num:158,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Restores 30 HP when at 1/2 max HP or less. Single use.",desc:"(Gen 2) Restores 30 HP when at 1/2 max HP or less. Single use."},
iceberry:{name:"Ice Berry",spritenum:381,isBerry:true,naturalGift:{basePower:80,type:"Grass"},num:152,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder is cured if it is burned. Single use.",desc:"(Gen 2) Holder is cured if it is burned. Single use."},
mintberry:{name:"Mint Berry",spritenum:65,isBerry:true,naturalGift:{basePower:80,type:"Water"},num:150,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder wakes up if it is asleep. Single use.",desc:"(Gen 2) Holder wakes up if it is asleep. Single use."},
miracleberry:{name:"Miracle Berry",spritenum:262,isBerry:true,naturalGift:{basePower:80,type:"Flying"},num:157,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder cures itself if it is confused or has a status condition. Single use.",desc:"(Gen 2) Holder cures itself if it is confused or has a status condition. Single use."},
mysteryberry:{name:"Mystery Berry",spritenum:244,isBerry:true,naturalGift:{basePower:80,type:"Fighting"},num:154,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Restores 5 PP to the first of the holder's moves to reach 0 PP. Single use.",desc:"(Gen 2) Restores 5 PP to the first of the holder's moves to reach 0 PP. Single use."},
pinkbow:{name:"Pink Bow",spritenum:444,num:251,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder's Normal-type attacks have 1.1x power.",desc:"(Gen 2) Holder's Normal-type attacks have 1.1x power."},
polkadotbow:{name:"Polkadot Bow",spritenum:444,num:251,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder's Normal-type attacks have 1.1x power.",desc:"(Gen 2) Holder's Normal-type attacks have 1.1x power."},
przcureberry:{name:"PRZ Cure Berry",spritenum:63,isBerry:true,naturalGift:{basePower:80,type:"Fire"},num:149,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder cures itself if it is paralyzed. Single use.",desc:"(Gen 2) Holder cures itself if it is paralyzed. Single use."},
psncureberry:{name:"PSN Cure Berry",spritenum:333,isBerry:true,naturalGift:{basePower:80,type:"Electric"},num:151,gen:2,isNonstandard:"Past",shortDesc:"(Gen 2) Holder is cured if it is poisoned. Single use.",desc:"(Gen 2) Holder is cured if it is poisoned. Single use."},
crucibellite:{name:"Crucibellite",spritenum:577,megaStone:{Crucibelle:"Crucibelle-Mega"},itemUser:["Crucibelle"],num:-1,gen:6,isNonstandard:"CAP",shortDesc:"If held by a Crucibelle, this item allows it to Mega Evolve in battle.",desc:"If held by a Crucibelle, this item allows it to Mega Evolve in battle."},
vilevial:{name:"Vile Vial",spritenum:752,fling:{basePower:60},onBasePowerPriority:15,forcedForme:"Venomicon-Epilogue",itemUser:["Venomicon-Epilogue"],num:-2,gen:8,isNonstandard:"CAP",shortDesc:"If held by a Venomicon, its Poison- and Flying-type attacks have 1.2x power.",desc:"If held by a Venomicon, its Poison- and Flying-type attacks have 1.2x power."},
metalstinger:{name:"Metal Stinger",spritenum:286,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2125) ||
                pokemon.baseSpecies.num === 2125) {
                return false;
            }
            return true;
        },itemUser:["Silent Sting"],num:-53,shortDesc:"If held by a Silent Sting, its Titan Buster is Steel type.",desc:"If held by a Silent Sting, its Titan Buster is Steel type."},
rockystinger:{name:"Rocky Stinger",spritenum:187,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2125) ||
                pokemon.baseSpecies.num === 2125) {
                return false;
            }
            return true;
        },itemUser:["Silent Sting"],num:-54,shortDesc:"If held by a Silent Sting, its Titan Buster is Rock type.",desc:"If held by a Silent Sting, its Titan Buster is Rock type."},
venomousstinger:{name:"Venomous Stinger",spritenum:343,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2125) ||
                pokemon.baseSpecies.num === 2125) {
                return false;
            }
            return true;
        },itemUser:["Silent Sting"],num:-55,shortDesc:"If held by a Silent Sting, its Titan Buster is Poison type.",desc:"If held by a Silent Sting, its Titan Buster is Poison type."},
grassystinger:{name:"Grassy Stinger",spritenum:292,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 2125) ||
                pokemon.baseSpecies.num === 2125) {
                return false;
            }
            return true;
        },itemUser:["Silent Sting"],num:-56,shortDesc:"If held by a Silent Sting, its Titan Buster is Grass type.",desc:"If held by a Silent Sting, its Titan Buster is Grass type."},
regicore:{name:"Regicore",spritenum:743,onTakeItem(item, pokemon, source) {
            if ((source && source.baseSpecies.num === 486) || pokemon.baseSpecies.num === 486) {
                return false;
            }
            return true;
        },onBasePowerPriority:15,onBasePower(basePower, user, target, move) {
            if (user.baseSpecies.name === ("Regigigas")) {
                return this.chainModify([4505, 4096]);
            }
        },itemUser:["Regigigas"],num:-57,shortDesc:"Regigigas: Nullifies Slow Start, 1.1x power attacks.",desc:"Regigigas: Nullifies Slow Start, 1.1x power attacks."},
planetorb:{name:"Planet Orb",spritenum:390,onSwitchInPriority:-1,onSwitchIn(pokemon) {
            if (pokemon.isActive &&
                pokemon.baseSpecies.name === "Regigigas" &&
                !pokemon.transformed) {
                pokemon.formeChange("Regigigas-Primal", this.effect, true);
            }
        },onTakeItem(item, source) {
            if (source.baseSpecies.baseSpecies === "Regigigas")
                return false;
            return true;
        },itemUser:["Regigigas"],isPrimalOrb:true,num:-58,shortDesc:"If held by a Regigigas, this item triggers its Primal Reversion in battle.",desc:"If held by a Regigigas, this item triggers its Primal Reversion in battle."}};
