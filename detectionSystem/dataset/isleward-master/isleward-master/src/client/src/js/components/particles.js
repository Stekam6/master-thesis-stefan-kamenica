import renderer from '../rendering/renderer';
import eventEmitter from '../system/events';
import particleDefaults from '../rendering/particles/particleDefaults';
import globalConfig from '../config';

export default {
	type: 'particles',
	emitter: null,

	originalFrequency: null,

	init (blueprint) {
		if (!document.hasFocus() && blueprint.ttl !== undefined && blueprint.ttl !== -1) {
			this.obj.destroyed = true;

			return;
		}

		eventEmitter.on('setParticleDensity', this.setParticleDensity.bind(this));

		this.blueprint = this.blueprint || {};
		this.blueprint.pos = {
			x: (this.obj.x * scale) + (scale / 2),
			y: (this.obj.y * scale) + (scale / 2)
		};
		this.ttl = blueprint.ttl;
		this.blueprint.obj = this.obj;

		this.originalFrequency = this.blueprint.frequency ?? particleDefaults.frequency;
		this.blueprint.frequency = this.getScaledFrequency();
		this.emitter = renderer.buildEmitter(this.blueprint);

		this.isFocused = document.hasFocus();

		this.onBlur = () => {
			this.isFocused = false;
			this.setVisible(this.obj.isVisible);
		};
		this.onFocus = () => {
			this.isFocused = true;
			this.setVisible(this.obj.isVisible);
		};

		window.addEventListener('blur', this.onBlur);
		window.addEventListener('focus', this.onFocus);

		this.setVisible(this.obj.isVisible);
	},

	getScaledFrequency: function () {
		/*
			newDensity = 100 means "use the ORIGINAL particle density".
			The emitter's default frequency is ~0.1 (normal particle rate).

			As density decreases, we INCREASE frequency (time between spawns),
			which means FEWER particles.

			At density = 0:
			frequency becomes 20× larger → 0.1 becomes ~2 seconds between particles
			(very sparse particles)
		*/

		// Clamp input to valid range (0 – 100) and convert to 0 – 1
		const density01 = Math.max(0, Math.min(100, globalConfig.particleDensity)) / 100;

		//density 100 → multiplier 1
		//density 0   → multiplier 20
		const multiplier = 1 + (1 - density01) * 19;

		return this.originalFrequency * multiplier;
	},

	setParticleDensity: function (_newDensity) {
		this.emitter.frequency = this.getScaledFrequency();
	},

	setVisible (visible) {
		//Sometimes, we make emitters stop emitting for a reason
		// for example, when an explosion stops
		if (!this.emitter.disabled)
			this.emitter.emit = visible && this.isFocused;
	},

	update () {
		const { ttl, destroyObject, emitter, obj } = this;

		if (ttl !== null && ttl !== undefined) {
			this.ttl--;
			if (this.ttl <= 0) {
				if (destroyObject)
					this.obj.destroyed = true;
				else
					this.destroyed = true;

				return;
			}
		}

		if (!emitter.emit)
			return;

		emitter.spawnPos.x = (obj.x * scale) + (scale / 2) + obj.offsetX;
		emitter.spawnPos.y = (obj.y * scale) + (scale / 2) + obj.offsetY;
	},

	destroy () {
		window.removeEventListener('blur', this.onBlur);
		window.removeEventListener('focus', this.onFocus);

		if (this.emitter)
			renderer.destroyEmitter(this.emitter);
	}
};
