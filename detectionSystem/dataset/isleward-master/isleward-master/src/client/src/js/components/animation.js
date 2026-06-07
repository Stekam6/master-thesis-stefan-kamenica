import renderer from '../rendering/renderer';

/*
CONFIG EXAMPLES

1) Basic sprite animation (contiguous cells via row/col)
{
	frames: 4,
	frameDelay: 4,
	sheet: 'attacks',
	row: 2,
	col: 0,
	loop: 1
}

2) Sprite animation with random speed per frame advance
{
	frames: 4,
	frameDelayRange: [2, 8],
	sheet: 'attacks',
	row: 2,
	col: 0,
	loop: Infinity
}

3) Sprite animation with explicit cell sequence
{
	cells: [53, 45, 5],
	frames: 3,
	frameDelay: 4,
	sheet: 'tiles',
	loop: Infinity
}

4) Fixed opacity (no opacityFrames)
{
	opacity: 0.6
}

5) Random opacity chosen once per instance
{
	randomOpacity: true
}

6) Random opacity chosen once per instance (range)
{
	randomOpacityRange: [0.3, 0.8]
}

7) Opacity animation driven by its own frames, independent timing
{
	opacity: 1,                         // base multiplier (applied on top of opacityFrames)
	opacityFrames: [1, 0.6, 0.9, 0.7],   // per opacityFrame
	opacityFrameDelay: 6,               // ticks per opacity step
	opacityLoop: Infinity               // loops opacity animation forever
}

8) Opacity animation with random timing per opacity step
{
	opacityFrames: [1, 0.6, 0.9, 0.7],
	opacityFrameDelayRange: [3, 18],
	opacityLoop: Infinity
}

9) Sprite + opacity, each with their own independent timing
{
	cells: [53, 45, 5],
	frames: 3,
	frameDelayRange: [2, 8],
	sheet: 'tiles',
	loop: Infinity,

	randomOpacityRange: [0.65, 0.95],
	opacityFrames: [1, 0.7, 0.9, 0.75],
	opacityFrameDelayRange: [4, 16],
	opacityLoop: Infinity
}

NOTES
- Sprite timing uses: frameDelay / frameDelayRange
- Opacity timing uses: opacityFrameDelay / opacityFrameDelayRange
- Final alpha = opacityResolved * opacityFrames[opacityFrame] (clamped 0..1)
- If row/col/cells are missing, sprite swapping is skipped but opacity can still animate.
*/

export default {
	type: 'animation',

	// Sprite animation
	frames: 4,
	frameDelay: 4,
	// [min, max]
	frameDelayRange: null,

	sheet: 'attacks',

	row: null,
	col: null,
	cells: null,

	// Opacity
	opacity: 1,
	opacityFrames: null,

	// If provided, opacity animates independently from sprite
	opacityFrameDelay: 4,
	// [min, max]
	opacityFrameDelayRange: null,

	opacityLoop: 1,
	opacityLoopCounter: 0,

	// If true, picks a random opacity in [0..1] once per instance
	randomOpacity: false,
	// If set, picks a random opacity in [min..max] once per instance
	randomOpacityRange: null,

	loop: 1,
	loopCounter: 0,

	frame: 0,
	frameDelayCd: 0,

	opacityFrame: 0,
	opacityFrameDelayCd: 0,

	oldSheetName: null,
	oldCell: null,
	oldTexture: null,
	oldAlpha: null,

	opacityResolved: 1,

	init () {
		const { template, obj: { sheetName, cell, sprite } } = this;

		if (!sprite)
			return true;

		this.oldSheetName = sheetName;
		this.oldCell = cell;
		this.oldTexture = sprite.texture;
		this.oldAlpha = sprite.alpha;

		this.frame = 0;
		this.loopCounter = 0;

		this.opacityFrame = 0;
		this.opacityLoopCounter = 0;

		for (let p in template)
			this[p] = template[p];

		this.opacityResolved = this.getInitialOpacity();
		this.frameDelayCd = this.getNextSpriteFrameDelay();

		this.opacityFrameDelayCd = this.getNextOpacityFrameDelay();

		this.applyFrameVisuals();
	},

	getNextSpriteFrameDelay () {
		const { frameDelayRange, frameDelay } = this;

		if (!frameDelayRange)
			return frameDelay;

		const min = frameDelayRange[0];
		const max = frameDelayRange[1];

		const low = Math.min(min, max);
		const high = Math.max(min, max);

		return low + Math.floor(Math.random() * (high - low + 1));
	},

	getNextOpacityFrameDelay () {
		const { opacityFrameDelayRange, opacityFrameDelay } = this;

		if (!opacityFrameDelayRange)
			return opacityFrameDelay;

		const min = opacityFrameDelayRange[0];
		const max = opacityFrameDelayRange[1];

		const low = Math.min(min, max);
		const high = Math.max(min, max);

		return low + Math.floor(Math.random() * (high - low + 1));
	},

	getInitialOpacity () {
		const { randomOpacityRange, randomOpacity, opacity } = this;

		if (Array.isArray(randomOpacityRange)) {
			const min = randomOpacityRange[0];
			const max = randomOpacityRange[1];

			const low = Math.min(min, max);
			const high = Math.max(min, max);

			return low + (Math.random() * (high - low));
		}

		if (randomOpacity) 
			return Math.random();

		return opacity;
	},

	getCurrentOpacityMultiplier () {
		const { opacityFrames, opacityFrame } = this;

		if (!Array.isArray(opacityFrames) || opacityFrames.length === 0)
			return 1;

		const idx = opacityFrame % opacityFrames.length;
		const v = opacityFrames[idx];

		if (typeof v !== 'number' || !Number.isFinite(v))
			return 1;

		return v;
	},

	getFinalAlpha () {
		const { opacityResolved } = this;

		let alpha = opacityResolved * this.getCurrentOpacityMultiplier();

		if (alpha < 0)
			alpha = 0;

		if (alpha > 1)
			alpha = 1;

		return alpha;
	},

	applyFrameVisuals () {
		this.setSprite();
		this.setOpacity();
	},

	setOpacity () {
		const { obj: { sprite } } = this;

		if (!sprite)
			return;

		sprite.alpha = this.getFinalAlpha();
	},

	setSprite () {
		const { row, col, frame, spritesheet, sheet, cells, obj: { sprite } } = this;

		if (!sprite)
			return;

		let hasCellConfig = false;

		if (Array.isArray(cells) && cells.length > 0)
			hasCellConfig = true;

		if (row !== null && row !== undefined && col !== null && col !== undefined)
			hasCellConfig = true;

		if (!hasCellConfig)
			return;

		let cell = null;

		if (Array.isArray(cells) && cells.length > 0)
			cell = cells[frame % cells.length];
		else
			cell = (row * 8) + col + frame;

		renderer.setSprite({
			sprite,
			cell,
			sheetName: spritesheet || sheet
		});
	},

	updateSprite () {
		if (this.frameDelayCd > 0) {
			this.frameDelayCd--;
			return;
		}

		this.frameDelayCd = this.getNextSpriteFrameDelay();
		this.frame++;

		if (this.frame === this.frames) {
			this.loopCounter++;

			if (this.loopCounter === this.loop) {
				this.destroyed = true;
				return;
			}

			this.frame = 0;
		}
	},

	updateOpacity () {
		if (!Array.isArray(this.opacityFrames) || this.opacityFrames.length === 0)
			return;

		if (this.opacityFrameDelayCd > 0) {
			this.opacityFrameDelayCd--;
			return;
		}

		this.opacityFrameDelayCd = this.getNextOpacityFrameDelay();
		this.opacityFrame++;

		if (this.opacityFrame === this.opacityFrames.length) {
			this.opacityLoopCounter++;

			if (this.opacityLoopCounter === this.opacityLoop) {
				this.opacityFrame = this.opacityFrames.length - 1;
				return;
			}

			this.opacityFrame = 0;
		}
	},

	update () {
		this.updateSprite();

		if (this.destroyed)
			return;

		this.updateOpacity();
		this.applyFrameVisuals();
	},

	destroy () {
		const {
			oldSheetName, oldCell, oldTexture, oldAlpha,
			obj: { sheetName, cell, sprite }
		} = this;

		if (!sprite)
			return;

		if (oldAlpha !== null && oldAlpha !== undefined)
			sprite.alpha = oldAlpha;

		//Make sure something didn't happen while we were in animation form
		// that made us change sprite
		if (oldSheetName === sheetName && oldCell === cell) {
			sprite.texture = oldTexture;
			return;
		}

		renderer.setSprite({
			sprite,
			cell,
			sheetName
		});
	}
};
