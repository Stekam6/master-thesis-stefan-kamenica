const waterDefinition = {
	seed: 12345,

	spritesheet: 'tiles',

	coverage: {
		cutoff: 0.48,
		feather: 0.07
	},

	noise: {
		type: 'perlin',
		scale: 0.06,
		octaves: 4,
		lacunarity: 2.0,
		gain: 0.5,

		domainWarp: {
			enabled: true,
			scale: 0.12,
			amp: 8.0
		},

		secondLayer: {
			enabled: true,
			scale: 0.18,
			octaves: 2,
			weight: 0.25
		}
	},

	depthSource: {
		distance: {
			diagonal: true,
			falloff: 'smoothstep'
		},
		combine: {
			distanceWeight: 0.8,
			noiseWeight: 0.2,
			bias: 0.0
		}
	},

	depthBands: {
		bands: [
			{
				id: 'shallow',
				minDistance: 0,
				maxDistance: 2,
				cells: [53, 54]
			},
			{
				id: 'deeper',
				minDistance: 1,
				maxDistance: 4,
				cells: [45, 46]
			},
			{
				id: 'moreDeeper',
				minDistance: 3,
				maxDistance: 10,
				cells: [5, 6]
			},
			{
				id: 'deepest',
				minDistance: 8,
				maxDistance: 28,
				cells: [189, 190]
			}
		]
	},

	blending: {
		edgeRules: {
			enabled: true,
			radius: 1,
			biasTowardShallower: 0.65
		}
	}
};

module.exports = waterDefinition;
