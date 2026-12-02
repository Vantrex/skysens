package de.vantrex.skysens.client.features.fishing.tracker;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The chat line Hypixel sends for each sea creature that bites, mapped to the creature. Every creature has its own
 * flavour text, there is no common pattern, so this is a table. All entries were captured in the user's own logs
 * (26.1.2 and the other profiles, 2026) as "DOUBLE HOOK! <text>" or as the plain text, except those marked below.
 * A creature that is missing is not counted (a "DOUBLE HOOK! ..." line with an unknown text is still recorded, as
 * {@code UNKNOWN}); add its line here. Pure.
 */
final class SeaCreatureMessages {

    private static final Map<String, String> MESSAGES = new HashMap<>();

    static {
        add("A Squid appeared.", "Squid");
        add("You caught a Sea Walker.", "Sea Walker");
        add("You caught a Stridersurfer.", "Stridersurfer");
        add("You reeled in a Sea Archer.", "Sea Archer");
        add("You hear trotting from beneath the waves, you caught a Nightmare.", "Nightmare");
        add("A Brineling interrupts you with a stream of bubbles!", "Brineling");
        add("A Drowned Captain takes hold of your bobber!", "Drowned Captain");
        add("A Dumpster Diver has emerged from the swamp!", "Dumpster Diver");
        add("A Fiery Scuttler inconspicuously waddles up to you, friends in tow.", "Fiery Scuttler");
        add("A Fire Eel slithers out from the depths.", "Fire Eel");
        add("A Flaming Worm surfaces from the depths!", "Flaming Worm");
        add("A Haggard stumbles to the shore, ready for a fight!", "Haggard");
        add("A Lava Flame flies out from beneath the lava.", "Lava Flame");
        add("A Lotus Guardian emerges, ready to protect the Atoll.", "Lotus Guardian");
        add("A Magma Pillar rises from the lava.", "Magma Pillar");
        add("A Snapping Turtle is coming your way, and it's ANGRY!", "Snapping Turtle");
        add("A Sprawl emerges from the blue, and it's looking for you!", "Sprawl");
        add("A gang of Liltads!", "Liltad");
        add("A garish set of tentacles arise. It's a Blue Ringed Octopus!", "Blue Ringed Octopus");
        add("A long snout breaks the surface of the water. It's an Alligator!", "Alligator");
        add("A majestic creature rises from the water. It's a Manta Ray.", "Manta Ray");
        add("A massive Titanoboa surfaces. Its body stretches as far as the eye can see.", "Titanoboa");
        add("A small but fearsome Lava Leech emerges.", "Lava Leech");
        add("A striped beast bounds from the depths, the wild Tiger Shark!", "Tiger Shark");
        add("A swampy mass of slime emerges, the Bayou Sludge!", "Bayou Sludge");
        add("A tiny fin emerges from the water, you've caught a Nurse Shark.", "Nurse Shark");
        add("An Oasis Sheep appears from the water.", "Oasis Sheep");
        add("An inquisitive Atoll Croaker takes the bait!", "Atoll Croaker");
        add("From beneath the lava appears a Magma Slug.", "Magma Slug");
        add("Frozen Steve fell into the pond long ago, never to resurface...until now!", "Frozen Steve");
        add("Hide no longer, a Great White Shark has tracked your scent and thirsts for your blood!", "Great White Shark");
        add("Huh? A Catfish!", "Catfish");
        add("Is it a frog? Is it a man? Well, yes, sorta, IT'S FROG MAN!!!!!!", "Frog Man");
        add("It looks like you've disrupted the Sea Witch's brewing session. Watch out, she's furious!", "Sea Witch");
        add("It must be a full moon, a Werewolf appears.", "Werewolf");
        add("It's a snowman! He looks harmless.", "Frosty");
        add("Look! A Wetwing emerges!", "Wetwing");
        add("Phew! It's only a Scarecrow.", "Scarecrow");
        add("Smells of burning. Must be a Fried Chicken.", "Fried Chicken");
        add("Something zips through the air - it's a Silkbreeze!", "Silkbreeze");
        add("Taurus and his steed emerge.", "Taurus");
        add("The Grinch stole Jerry's Gifts...get them back!", "Grinch");
        add("The Loch Emperor arises from the depths.", "Loch Emperor");
        add("The Rider of the Deep has emerged.", "Rider of the Deep");
        add("The Trash Gobbler is hungry for you!", "Trash Gobbler");
        add("The desolate wail of a Banshee breaks the silence.", "Banshee");
        add("The laughter of a Torrid echoes through the air.", "Torrid");
        add("The sky darkens and the air thickens. The end times are upon us: Ragnarok is here.", "Ragnarok");
        add("The spirit of a long lost Phantom Fisher has come to haunt you.", "Phantom Fisher");
        add("The water bubbles and froths. A massive form emerges- you have disturbed the Wiki Tiki! You shall pay the price.", "Wiki Tiki");
        add("This can't be! The manifestation of death himself!", "Grim Reaper");
        add("Trouble's brewing, it's a Fireproof Witch!", "Fireproof Witch");
        add("Watch out! It's Jumpin' Jack.", "Jumpin' Jack");
        add("What even is that?! A... gorF?", "gorF");
        add("You feel a burning sensation as you reel in a Volcanic Snail!", "Volcanic Snail");
        add("You feel the heat radiating as a Pyroclastic Worm surfaces.", "Pyroclastic Worm");
        add("You found a forgotten Nutcracker laying beneath the ice.", "Nutcracker");
        add("You get an inkling that you've caught... an Inkling!", "Inkling");
        add("You have angered a legendary creature... Lord Jawbus has arrived.", "Lord Jawbus");
        add("You hear a faint Moo from the lava... A Moogma appears.", "Moogma");
        add("You hear a massive rumble as Thunder emerges.", "Thunder");
        add("You spot a fin as blue as the water it came from, it's a Blue Shark.", "Blue Shark");
        add("You've discovered a Guardian Defender of the sea.", "Guardian Defender");
        add("You've hooked a Bogged!", "Bogged");
        add("You've hooked an Ent, as ancient as the forest itself.", "Ent");
        // only seen without the "DOUBLE HOOK!" prefix
        add("The Water Hydra has come to test your strength.", "Water Hydra");
        add("WOAH! A Plhlegblast appeared.", "Plhlegblast");
    }

    private SeaCreatureMessages() {
    }

    private static void add(String message, String name) {
        MESSAGES.put(message, name);
    }

    /** The creature a (prefix-free, stripped) line announces, empty if it isn't a known sea creature line. */
    static Optional<String> creature(String line) {
        return Optional.ofNullable(MESSAGES.get(line));
    }

}
