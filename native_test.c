#include "finder.c"
#include <stdio.h>
#include <time.h>
static void setf(int i, int type, int c, int r, int min, int a, int b, int max, int y) {
	int *f = filters + i * FW; memset(f, 0, FW * 4);
	f[0]=type; f[1]=c; f[4]=r; f[5]=min; f[6]=a; f[7]=b; f[8]=max; f[9]=y; f[10]=0;
}
int main(int argc, char **argv) {
	init();
	uint64_t seeds[] = {0ULL, 12345ULL, (uint64_t)-4172144997902289642LL};
	for (int k = 0; k < 3; k++) {
		begin(seeds[k]);
		Pos s = getSpawnPos();
		int b = getBiomeAt(over(), 4, s.x>>2, 63>>2, s.z>>2);
		printf("seed %lld spawn %d %d biome %s\n", (long long)seeds[k], s.x, s.z, biome2str(MC,b));
		int sts[] = {Village, Ancient_City, Trial_Chambers, Ruined_Portal, Desert_Pyramid, Mansion, Monument, Outpost, Fortress, Bastion};
		for (int t = 0; t < 10; t++) {
			nd = 0;
			int c = countStructures(0, sts[t], 0, 0, 1500, 0, 0, 0, 0);
			// nearest
			int best = -1; long long bd = 1LL<<60;
			for (int i = 0; i < nd; i++) { long long d = (long long)details[i*4+2]*details[i*4+2]+(long long)details[i*4+3]*details[i*4+3]; if (d<bd){bd=d;best=i;} }
			printf("  %-16s %3d within 1500 of 0,0", struct2str(sts[t]), c);
			if (best>=0) printf("   nearest %d %d", details[best*4+2], details[best*4+3]);
			printf("\n");
		}
		StrongholdIter sh; initFirstStronghold(&sh, MC, seeds[k]); nextStronghold(&sh, over());
		printf("  first stronghold %d %d\n", sh.pos.x, sh.pos.z);
	}
	// speed: village within 300 of spawn + spawn biome plains-ish land
	nf = 2;
	setf(0, F_STRUCTURE, C_SPAWN, 300, 1, Village, 0, -1, 63);
	setf(1, F_BIOME_NEAR, C_SPAWN, 400, 0, cherry_grove, 0, -1, 63);
	set_random(1, 2);
	clock_t t0 = clock(); int tested = 0, found_n = 0;
	while (clock() - t0 < 5 * CLOCKS_PER_SEC && found_n < 5) {
		int m; tested += scan(0, 0, 0, 1, 50, &m);
		if (m) { found_n++; printf("match %lld after %d\n", (long long)found, tested); test_seed(found_hi(), found_lo());
			for (int i = 0; i < nd; i++) printf("   f%d kind %d at %d %d\n", details[i*4], details[i*4+1], details[i*4+2], details[i*4+3]); }
	}
	printf("speed: %.0f seeds/s\n", tested / ((clock()-t0)/(double)CLOCKS_PER_SEC));
	return 0;
}
