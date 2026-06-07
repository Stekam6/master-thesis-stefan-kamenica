import { hash32, rand01, randInt, simplex } from './helpers/noiseHelpers';
import * as pixi from 'pixi.js';
import { Particle } from 'pixi.js';
import tileOpacity from './tileOpacity';
import physics from '../misc/physics';
import eventEmitter from '../system/events';
import globalConfig from '../config';

let extension;

const waterManager = {
	waterContainer: null,

	renderer: null,
    
	// State
	map: null,
	collisionMap: null,
	waterDefinition: null,
	seed: 0,
	bandThresholds: [],
	// flat index = x * height + y
	waterTiles: null,
	waterWidth: 0,
	waterHeight: 0,
	
	// Distance field cache
	distanceField: null,
	
	init (renderer) {
		this.renderer = renderer;

		extension = globalConfig.oceanDistance;

		eventEmitter.on('setOceanDistance', this.setOceanDistance.bind(this));

		// Create water container using ParticleContainer (between tileSprites and objects)
		this.waterContainer = new pixi.ParticleContainer({
			dynamicProperties: {
				position: false
			}
		});
		this.waterContainer.layer = 'water';
        
		// Insert containers into renderer stage
		const stage = renderer.app.stage;
		const tileSpritesIndex = stage.getChildIndex(renderer.layers.tileSprites);
        
		// Insert water container after tileSprites
		stage.addChildAt(this.waterContainer, tileSpritesIndex + 1);
	},

	setOceanDistance (newOceanDistance) {
		extension = newOceanDistance;

		this.clean();

		this.onGetMap();
	},

	onGetMap ({ map = this.map, collisionMap = this.collisionMap, waterDefinition = this.waterDefinition } = {}) {
		const renderer = this.renderer;
		this.map = map;
		this.collisionMap = collisionMap;
		this.waterDefinition = waterDefinition;

		const depthBands = this.waterDefinition.depthBands.bands;
		depthBands[depthBands.length - 1].maxDistance = extension;

		this.seed = waterDefinition.seed ?? 0;
        
		// Clean up previous water
		this.clean();
        
		// Build water mask (identify water candidate cells)
		const waterMask = this.buildWaterMaskFromMap(map, renderer.hiddenRooms);
        
		// Resolve band mappings (distance-based)
		this.bandMappings = this.resolveBandMappings(waterDefinition, this.seed);
        
		// Build water sprites
		this.buildWaterSprites(renderer, waterMask);
	},

	update () {
		if (!this.waterDefinition)
			return;
	},

	buildWaterMaskFromMap (map, hiddenRooms) {
		const interiors = hiddenRooms.filter(f => !!f.interior);

		const w = map.length;
		const h = map[0].length;
		// Extend water by x tiles in all directions
		const newW = w + (extension * 2);
		const newH = h + (extension * 2);
		const waterMask = [];
        
		// Initialize extended water mask with all water (true)
		for (let x = 0; x < newW; x++) {
			waterMask[x] = [];
			for (let y = 0; y < newH; y++) 
				waterMask[x][y] = true;
		}
        
		// Copy original map water/land data into the center of the extended mask
		for (let x = 0; x < w; x++) {
			for (let y = 0; y < h; y++) {
				const cell = map[x][y];

				// Authored tiles are land (false), empty cells are water (true)
				let isLand = (
					cell.some(tileId => tileId !== '0' && tileId !== '') &&
					!interiors.some(f => {
						return physics.isInArea(x, y, f);
					})
				);
				if (
					isLand &&
					cell.length === 2 &&
					cell[0] === '0' &&
					tileOpacity.allowWater(cell[1] - 1)
				)
					isLand = false;

				waterMask[x + extension][y + extension] = !isLand;
			}
		}
        
		return waterMask;
	},

	isNearLand (x, y, waterMask) {
		const w = waterMask.length;
		const h = waterMask[0].length;
        
		// Check 4-neighbors
		const neighbors = [
			[x - 1, y], [x + 1, y], [x, y - 1], [x, y + 1]
		];
        
		for (const [nx, ny] of neighbors) {
			if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
				if (!waterMask[nx][ny]) 
					return true;
			}
		}
        
		return false;
	},

	sampleNoiseDepth (x, y, noiseCfg, seed) {
		// Generate base noise using simplex
		const noiseValue = simplex.generate(x, y, noiseCfg, seed);

		// Normalize noise from roughly [-1..1] to [0..1]
		let normalized = (noiseValue + 1) / 2;
		
		// Apply coverage cutoff and feathering if specified
		const cutoff = noiseCfg.coverage?.cutoff || 0.5;
		const feather = noiseCfg.coverage?.feather || 0.0;
		
		if (feather > 0) {
			// Apply feathering near cutoff
			const distance = Math.abs(normalized - cutoff);
			if (distance < feather) {
				const factor = distance / feather;
				normalized = cutoff + (normalized - cutoff) * factor;
			}
		}
		
		return Math.max(0, Math.min(1, normalized));
	},

	validateDepth (depth, source) {
		// Handle NaN and Infinity
		if (!isFinite(depth)) {
			console.warn(`Invalid depth value (${source}): ${depth}, clamping to 0.5`);
			return 0.5;
		}
		
		// Clamp to [0, 1] range
		const clamped = Math.max(0, Math.min(1, depth));
		
		// Warn if clamping occurred
		if (depth !== clamped) 
			console.warn(`Depth value clamped (${source}): ${depth} -> ${clamped}`);
		
		return clamped;
	},

	combineDepth (distanceNormalized, noiseNormalized, combineCfg) {
		let dw = combineCfg.distanceWeight;
		let nw = combineCfg.noiseWeight;
		let b = combineCfg.bias;

		// defaults without destructuring (faster in hot loops)
		if (dw === undefined) dw = 0.8;
		if (nw === undefined) nw = 0.2;
		if (b === undefined) b = 0.0;

		// clamp weights to >= 0
		if (dw < 0) dw = 0;
		if (nw < 0) nw = 0;

		let depth = distanceNormalized * dw + noiseNormalized * nw + b;

		// clamp to [0, 1]
		if (depth < 0) return 0;
		if (depth > 1) return 1;
		return depth;
	},

	resolveBandMappings (waterDefinition, seed) {
		const bands = waterDefinition.depthBands.bands;
		// distance -> array of band IDs
		const distanceToBands = new Map();
		
		// Build mapping of distances to bands
		for (let i = 0; i < bands.length; i++) {
			const band = bands[i];
			const minDist = band.minDistance || 0;
			const maxDist = band.maxDistance || Infinity;
			
			// Add this band to all distances in its range
			for (let dist = minDist; dist <= maxDist; dist++) {
				if (!distanceToBands.has(dist)) 
					distanceToBands.set(dist, []);
				
				distanceToBands.get(dist).push(i);
			}
		}
		
		return distanceToBands;
	},

	pickCell (pool, defaultSheet, hash) {
		if (!pool || pool.length === 0) 
			return { cell: 0, sheetName: defaultSheet };
        
		// Select index using hash
		const index = randInt(0, pool.length - 1, hash);
		const entry = pool[index];
        
		// Handle both number and object entries
		if (typeof entry === 'number') 
			return { cell: entry, sheetName: defaultSheet };
		else if (typeof entry === 'object' && entry.cell !== undefined) {
			return {
				cell: entry.cell,
				sheetName: entry.spritesheet || defaultSheet
			};
		}
        
		return { cell: 0, sheetName: defaultSheet };
	},

	buildWaterSprites (renderer, waterMask) {
		const { waterDefinition, seed } = this;
		const noiseCfg = waterDefinition.noise;
		const depthSourceCfg = waterDefinition.depthSource;

		const defaultSheet = waterDefinition.spritesheet;
		const feather = waterDefinition.coverage.feather;
		const edgeRulesEnabled = waterDefinition.blending.edgeRules?.enabled;

		const w = waterMask.length;
		const h = waterMask[0].length;
		this.waterWidth = w;
		this.waterHeight = h;

		const size = w * h;

		// Flat storage instead of Map
		if (!this.waterTiles || this.waterTiles.length !== size)
			this.waterTiles = new Array(size);

		let distanceField = null;

		if (depthSourceCfg) 
			distanceField = this.computeDistanceField(waterMask, depthSourceCfg.distance);

		for (let x = 0; x < w; x++) {
			for (let y = 0; y < h; y++) {
				if (!waterMask[x][y])
					continue;

				const index = x * h + y;

				let depthNormalized;
				let distanceToLand = 0;

				const distanceNormalized = distanceField.normalized[x][y];
				const noiseNormalized = this.sampleNoiseDepth(x, y, noiseCfg, seed);
				depthNormalized = this.combineDepth(distanceNormalized, noiseNormalized, depthSourceCfg.combine);
				distanceToLand = distanceField.raw[x][y];

				const rawDistance = distanceToLand | 0;

				const availableBands = this.bandMappings.get(rawDistance);
				if (!availableBands || !availableBands.length)
					continue;

				// Single hash per tile
				const hash = hash32(seed, x, y, 2000);

				let bandId = availableBands[randInt(0, availableBands.length - 1, hash)];

				if (feather > 0 && distanceToLand <= 1) {
					const bias = rand01(hash) * feather;
					if (bandId > 0 && bias > 0.5)
						bandId--;
				}

				if (edgeRulesEnabled)
					bandId = this.applyEdgeRules(x, y, bandId, waterMask);

				const band = waterDefinition.depthBands.bands[bandId];
				const cellEntry = this.pickCell(band.cells, defaultSheet, hash);

				const scaledX = (x - extension) * scale;
				const scaledY = (y - extension) * scale;

				let flipped = false;
				if (tileOpacity.canFlip(cellEntry.cell) && Math.random() < 0.4)
					flipped = true;

				const texture = renderer.getTexture(cellEntry.sheetName, cellEntry.cell);
				const frame = texture.frame;
				const scaleFactor = scale / frame.width;

				const particle = new Particle({
					texture,
					x: flipped ? scaledX + scale : scaledX,
					y: scaledY,
					scaleX: flipped ? -scaleFactor : scaleFactor,
					scaleY: scaleFactor,
					alpha: 0.35 + (Math.random() * 0.48)
				});

				this.waterContainer.addParticle(particle);
				particle.type = cellEntry.cell;

				this.waterTiles[index] = {
					sprite: particle,
					bandId,
					depth: depthNormalized,
					distance: distanceToLand,
					cellEntry
				};
			}
		}

		this.waterContainer.update();
	},

	computeDistanceField (waterMask, config = {}) {
		const w = waterMask.length;
		const h = waterMask[0].length;
		const size = w * h;

		const INF = 1e9;
		const SQRT2 = 1.41421356237;

		// Float because of diagonal weights
		const distances = new Float32Array(size);
		distances.fill(INF);

		// Ring-buffer queue
		const queue = new Uint32Array(size);
		let qStart = 0;
		let qEnd = 0;

		// Initialize from land
		for (let x = 0; x < w; x++) {
			for (let y = 0; y < h; y++) {
				if (!waterMask[x][y]) {
					const i = x * h + y;
					distances[i] = 0;
					queue[qEnd++] = i;
				}
			}
		}

		// 8-directional chamfer
		const dirs = [
			[-1, 0, 1],
			[1, 0, 1],
			[0, -1, 1],
			[0, 1, 1],
			[-1, -1, SQRT2],
			[-1, 1, SQRT2],
			[1, -1, SQRT2],
			[1, 1, SQRT2]
		];

		while (qStart < qEnd) {
			const i = queue[qStart++];
			const x = (i / h) | 0;
			const y = i % h;
			const baseDist = distances[i];

			for (let d = 0; d < 8; d++) {
				const nx = x + dirs[d][0];
				const ny = y + dirs[d][1];

				if (nx < 0 || nx >= w || ny < 0 || ny >= h)
					continue;

				const ni = nx * h + ny;
				const newDist = baseDist + dirs[d][2];

				if (newDist < distances[ni]) {
					distances[ni] = newDist;
					queue[qEnd++] = ni;
				}
			}
		}

		// Find max
		let maxDistance = 1;
		for (let i = 0; i < size; i++) {
			if (distances[i] !== INF && distances[i] > maxDistance)
				maxDistance = distances[i];
		}

		// Build result
		const raw = Array.from({ length: w }, () => new Array(h));
		const normalized = Array.from({ length: w }, () => new Array(h));

		for (let x = 0; x < w; x++) {
			for (let y = 0; y < h; y++) {
				const i = x * h + y;
				const d = distances[i];

				raw[x][y] = d;

				let n = d === INF ? 1 : d / maxDistance;

				normalized[x][y] = n;
			}
		}

		return { raw, normalized };
	},

	applyEdgeRules (x, y, currentBandId, waterMask) {
		const { waterDefinition } = this;
		const cfg = waterDefinition.blending.edgeRules;
		const w = waterMask.length;
		const h = waterMask[0].length;
        
		let shallowerNeighbors = 0;
		let totalNeighbors = 0;
        
		// Check neighbors within radius
		for (let dx = -cfg.radius; dx <= cfg.radius; dx++) {
			for (let dy = -cfg.radius; dy <= cfg.radius; dy++) {
				if (dx === 0 && dy === 0) continue;
                
				const nx = x + dx;
				const ny = y + dy;
                
				if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
					const index = nx * this.waterHeight + ny;
					const neighbor = this.waterTiles[index];
                    
					if (neighbor && neighbor.bandId < currentBandId) 
						shallowerNeighbors++;
                    
					totalNeighbors++;
				}
			}
		}
        
		if (totalNeighbors > 0) {
			const ratio = shallowerNeighbors / totalNeighbors;
			const hash = hash32(this.seed, x, y, 12000);
            
			if (rand01(hash) < cfg.biasTowardShallower * ratio) 
				return Math.max(0, currentBandId - 1);
		}
        
		return currentBandId;
	},

	sampleDepthAtPoint (x, y) {
		// Convert world coordinates to extended coordinates
		const extendedX = x + 28;
		const extendedY = y + 28;
		
		// Check if the position is water by looking up in waterTiles map
		const index = extendedX * this.waterHeight + extendedY;
		const waterTile = this.waterTiles[index];
		
		if (waterTile) {
			// Position is water, return stored depth
			return waterTile.depth;
		}
		
		// Position is not water, spiral outward to find water
		return this.spiralSearchForWater(extendedX, extendedY);
	},

	spiralSearchForWater (extendedX, extendedY) {
		const maxRadius = 100;
		
		for (let radius = 1; radius <= maxRadius; radius++) {
			const waterDepths = [];
			
			// Check all points on the square perimeter at this radius
			// Top edge (y = extendedY - radius)
			for (let x = extendedX - radius; x <= extendedX + radius; x++) {
				const index = x * this.waterHeight + (extendedY - radius);
				const waterTile = this.waterTiles[index];
				if (waterTile) waterDepths.push(waterTile.depth);
			}
			
			// Bottom edge (y = extendedY + radius)
			for (let x = extendedX - radius; x <= extendedX + radius; x++) {
				const index = x * this.waterHeight + (extendedY + radius);
				const waterTile = this.waterTiles[index];
				if (waterTile) waterDepths.push(waterTile.depth);
			}
			
			// Left edge (x = extendedX - radius, excluding corners already checked)
			for (let y = extendedY - radius + 1; y <= extendedY + radius - 1; y++) {
				const index = (extendedX - radius) * this.waterHeight + y;
				const waterTile = this.waterTiles[index];
				if (waterTile) waterDepths.push(waterTile.depth);
			}
			
			// Right edge (x = extendedX + radius, excluding corners already checked)
			for (let y = extendedY - radius + 1; y <= extendedY + radius - 1; y++) {
				const index = (extendedX + radius) * this.waterHeight + y;
				const waterTile = this.waterTiles[index];
				if (waterTile) waterDepths.push(waterTile.depth);
			}
			
			// If we found water in this band, return the average depth
			if (waterDepths.length > 0) {
				const averageDepth = waterDepths.reduce((sum, depth) => sum + depth, 0) / waterDepths.length;
				return averageDepth;
			}
		}
		
		// If no water found within max radius, return default depth
		return 0.5;
	},

	getWaterTileForDepth (depth, x, y) {
		// This method extracts the tile selection logic from buildWaterSprites
		// to allow consistent water tile selection based on depth values
		
		if (!this.waterDefinition || !this.bandMappings)
			return { cell: 0, sheetName: this.waterDefinition?.spritesheet || 'water' };
		
		const { waterDefinition, seed } = this;
		const defaultSheet = waterDefinition.spritesheet;
		
		// Determine band ID based on depth (we'll use a simplified mapping for this helper)
		// In the full system, band ID is determined by distance, but for this helper
		// we'll map depth to band ID proportionally
		const bands = waterDefinition.depthBands.bands;
		let bandId = 0;
		
		if (bands.length > 1) {
			// Map depth (0.0 to 1.0) to band index
			const bandIndex = Math.floor(depth * bands.length);
			bandId = Math.max(0, Math.min(bands.length - 1, bandIndex));
		}
		
		// Apply shoreline feathering if configured
		const hash = hash32(seed, x, y, 2000);
		const feather = waterDefinition.coverage.feather;
		
		if (feather > 0) {
			const bias = rand01(hash) * feather;
			if (bandId > 0 && bias > 0.5) 
				bandId = Math.max(0, bandId - 1);
		}
		
		const band = bands[bandId];
		
		// Select cell from band pool
		const cellEntry = this.pickCell(band.cells, defaultSheet, hash);
		
		return cellEntry;
	},

	clean () {
		this.waterContainer.removeParticles(0, this.waterContainer.particleChildren.length);
		this.waterContainer.update();
		if (this.waterTiles) {
			this.waterTiles.length = 0;
			this.waterTiles = null;
		}
	}
};

export default waterManager;
