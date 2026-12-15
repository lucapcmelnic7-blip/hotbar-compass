// Prints the finder's answers for comparison with a real server: spawn, nearest structures from spawn.
#include "finder.c"
#include <stdio.h>
#include <stdlib.h>
static void nearest(const char *name, int st, int cx, int cz, int r) {
	nd = 0;
	countStructures(0, st, cx, cz, r, 0, 0, 0, 0);
	printf("%s", name);
	for (int i = 0; i < nd; i++) printf(" %d,%d", details[i*4+2], details[i*4+3]);
	printf("\n");
}
int main(int argc, char **argv) {
	init();
	uint64_t seed = (uint64_t) strtoll(argv[1], 0, 10);
	begin(seed);
	Pos s = getSpawnPos();
	printf("spawn %d,%d\n", s.x, s.z);
	printf("spawnbiome %s\n", biome2str(MC, getBiomeAt(over(), 4, s.x >> 2, 256 >> 2, s.z >> 2)));
	nearest("village", Village, s.x, s.z, 3000);
	nearest("ancient_city", Ancient_City, s.x, s.z, 3000);
	nearest("trial_chambers", Trial_Chambers, s.x, s.z, 1500);
	nearest("ruined_portal", Ruined_Portal, s.x, s.z, 1500);
	nearest("monument", Monument, s.x, s.z, 3000);
	nearest("pillager_outpost", Outpost, s.x, s.z, 3000);
	nearest("desert_pyramid", Desert_Pyramid, s.x, s.z, 3000);
	nearest("jungle_pyramid", Jungle_Temple, s.x, s.z, 3000);
	nearest("swamp_hut", Swamp_Hut, s.x, s.z, 3000);
	nearest("igloo", Igloo, s.x, s.z, 3000);
	nearest("shipwreck", Shipwreck, s.x, s.z, 1500);
	nearest("trail_ruins", Trail_Ruins, s.x, s.z, 3000);
	nearest("fortress", Fortress, s.x, s.z, 1500);
	nearest("bastion_remnant", Bastion, s.x, s.z, 1500);
	nearest("end_city", End_City, s.x, s.z, 3000);
	const int bs[] = {cherry_grove, mushroom_fields, badlands, jungle};
	const char *bn[] = {"cherry_grove", "mushroom_fields", "badlands", "jungle"};
	for (int k = 0; k < 4; k++) {
		int best = -1;
		for (int ring = 0; ring <= 3000 / 8 && best < 0; ring++)
			for (int i = -ring; i <= ring && best < 0; i++)
				for (int j = -ring; j <= ring; j++) {
					if (i != -ring && i != ring && j != -ring && j != ring) continue;
					int x = s.x + i * 8, z = s.z + j * 8;
					if (getBiomeAt(over(), 4, x >> 2, 256 >> 2, z >> 2) == bs[k]) { best = (int) sqrt((double) (x - s.x) * (x - s.x) + (double) (z - s.z) * (z - s.z)); break; }
				}
		printf("biome_%s %d\n", bn[k], best);
	}
	StrongholdIter sh; initFirstStronghold(&sh, MC, seed);
	printf("stronghold");
	for (int i = 0; i < 3; i++) { nextStronghold(&sh, over()); printf(" %d,%d", sh.pos.x, sh.pos.z); }
	printf("\n");
	return 0;
}
