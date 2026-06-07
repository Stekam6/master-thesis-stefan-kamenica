/**
 * Deterministic hash-based RNG and noise utilities for water system
 */

/**
 * 32-bit hash function for deterministic random generation
 * @param {number} seed - Base seed
 * @param {number} x - X coordinate
 * @param {number} y - Y coordinate  
 * @param {number} extra - Additional seed component
 * @returns {number} 32-bit hash value
 */
export const hash32 = (seed, x, y, extra = 0) => {
	let h = seed ^ x ^ y ^ extra;
	h = Math.imul(h ^ (h >>> 17), 3432918353);
	h = Math.imul(h ^ (h >>> 15), 461845907);
	return (h ^ (h >>> 16)) >>> 0;
};

/**
 * Convert 32-bit hash to float [0..1]
 * @param {number} hash - 32-bit hash value
 * @returns {number} Float in range [0..1]
 */
export const rand01 = hash => {
	return (hash >>> 0) / 4294967295;
};

/**
 * Generate random integer in range [min, max] inclusive
 * @param {number} min - Minimum value
 * @param {number} max - Maximum value
 * @param {number} hash - Hash value
 * @returns {number} Random integer
 */
export const randInt = (min, max, hash) => {
	const range = max - min + 1;
	return min + Math.floor(rand01(hash) * range);
};

/**
 * Simplex noise implementation for 2D coordinates
 */
class SimplexNoise {
	constructor () {
		this.init();
	}

	init () {
		// Permutation table for simplex noise
		this.perm = new Uint8Array(512);
		this.grad3 = [
			[1, 1, 0], [-1, 1, 0], [1, -1, 0], [-1, -1, 0],
			[1, 0, 1], [-1, 0, 1], [1, 0, -1], [-1, 0, -1],
			[0, 1, 1], [0, -1, 1], [0, 1, -1], [0, -1, -1]
		];
        
		// Initialize permutation table with deterministic values
		const p = new Uint8Array(256);
		for (let i = 0; i < 256; i++) p[i] = i;
        
		// Fisher-Yates shuffle with deterministic seed
		for (let i = 255; i > 0; i--) {
			const j = randInt(0, i, hash32(12345, i, 0));
			const temp = p[i];
			p[i] = p[j];
			p[j] = temp;
		}
        
		// Duplicate for wrapping
		for (let i = 0; i < 256; i++) 
			this.perm[i] = this.perm[i + 256] = p[i];
	}

	/**
     * Generate 2D simplex noise
     * @param {number} x - X coordinate
     * @param {number} y - Y coordinate
     * @returns {number} Noise value roughly in [-1..1]
     */
	noise (x, y) {
		const F2 = 0.5 * (Math.sqrt(3.0) - 1.0);
		const G2 = (3.0 - Math.sqrt(3.0)) / 6.0;

		let n0, n1, n2;

		// Skew the input space to determine which simplex cell we're in
		const s = (x + y) * F2;
		const i = Math.floor(x + s);
		const j = Math.floor(y + s);

		const t = (i + j) * G2;
		const X0 = i - t;
		const Y0 = j - t;
		const x0 = x - X0;
		const y0 = y - Y0;

		// Determine which simplex we are in
		let i1, j1;
		if (x0 > y0) {
			i1 = 1; j1 = 0;
		} else {
			i1 = 0; j1 = 1;
		}

		// Offsets for second corner
		const x1 = x0 - i1 + G2;
		const y1 = y0 - j1 + G2;

		// Offsets for third corner
		const x2 = x0 - 1.0 + 2.0 * G2;
		const y2 = y0 - 1.0 + 2.0 * G2;

		// Work out the hashed gradient indices and gradients
		const ii = i & 255;
		const jj = j & 255;

		const gi0 = this.perm[ii + this.perm[jj]] % 12;
		const gi1 = this.perm[ii + i1 + this.perm[jj + j1]] % 12;
		const gi2 = this.perm[ii + 1 + this.perm[jj + 1]] % 12;

		// Calculate noise contributions from the three corners
		let t0 = 0.5 - x0 * x0 - y0 * y0;
		if (t0 < 0) n0 = 0.0;
		else {
			t0 *= t0;
			n0 = t0 * t0 * this.dot(this.grad3[gi0], x0, y0);
		}

		let t1 = 0.5 - x1 * x1 - y1 * y1;
		if (t1 < 0) n1 = 0.0;
		else {
			t1 *= t1;
			n1 = t1 * t1 * this.dot(this.grad3[gi1], x1, y1);
		}

		let t2 = 0.5 - x2 * x2 - y2 * y2;
		if (t2 < 0) n2 = 0.0;
		else {
			t2 *= t2;
			n2 = t2 * t2 * this.dot(this.grad3[gi2], x2, y2);
		}

		// Add contributions from the three corners
		return 70.0 * (n0 + n1 + n2);
	}

	dot (g, x, y) {
		return g[0] * x + g[1] * y;
	}

	/**
     * Generate fractal Brownian motion (fBM) noise
     * @param {number} x - X coordinate
     * @param {number} y - Y coordinate
     * @param {object} config - Noise configuration
     * @returns {number} fBM noise value
     */
	fbm (x, y, config) {
		let value = 0;
		let amplitude = 1;
		let frequency = config.scale;
		let lacunarity = config.lacunarity;
		let gain = config.gain;

		for (let i = 0; i < config.octaves; i++) {
			value += this.noise(x * frequency, y * frequency) * amplitude;
			amplitude *= gain;
			frequency *= lacunarity;
		}

		return value;
	}

	/**
     * Apply domain warp to coordinates
     * @param {number} x - X coordinate
     * @param {number} y - Y coordinate
     * @param {object} config - Warp configuration
     * @returns {object} Warped coordinates {x, y}
     */
	applyDomainWarp (x, y, config) {
		if (!config.enabled) return { x, y };

		const warpX = this.noise(x * config.scale, y * config.scale) * config.amp;
		const warpY = this.noise(x * config.scale + 1000, y * config.scale + 1000) * config.amp;

		return {
			x: x + warpX,
			y: y + warpY
		};
	}

	/**
     * Generate noise with optional domain warp and second layer
     * @param {number} x - X coordinate
     * @param {number} y - Y coordinate
     * @param {object} config - Noise configuration
     * @param {number} seed - Seed for deterministic generation
     * @returns {number} Final noise value
     */
	generate (x, y, config, seed) {
		// Apply domain warp if enabled
		let coords = this.applyDomainWarp(x, y, config.domainWarp || {});
        
		// Generate base fBM noise
		let value = this.fbm(coords.x, coords.y, config);

		// Add second layer if enabled
		if (config.secondLayer && config.secondLayer.enabled) {
			const secondValue = this.fbm(x * config.secondLayer.scale, y * config.secondLayer.scale, {
				scale: config.secondLayer.scale,
				octaves: config.secondLayer.octaves,
				lacunarity: config.lacunarity,
				gain: config.gain
			});
            
			value = value * (1 - config.secondLayer.weight) + secondValue * config.secondLayer.weight;
		}

		return value;
	}
}

// Export singleton instance
export const simplex = new SimplexNoise();
