// options.js
import events from '../../../js/system/events';
import template from './template.html?raw';
import './styles.css';
import globals from '../../../js/system/globals';
import config from '../../../js/config';
import client from '../../../js/system/client';

export default {
	tpl: template,
	centered: true,
	modal: true,
	hasClose: true,
	isFlex: true,

	// Debounce timers for options
	debounceTimers: {},

	postRender () {
		this.onEvent('onOpenOptions', this.show.bind(this));
		this.onEvent('onUiKeyDown', this.onUiKeyDown.bind(this));

		const { clientOptions } = globals.clientConfig;
		const { meta } = clientOptions;

		// Generate tabs for each section
		this.generateTabs(meta);
		
		// Set up tab switching
		this.setupTabSwitching();

		// Initialize with first tab selected
		this.switchToTab(0);
	},

	generateTabs (meta) {
		const tabsContainer = this.find('.tabs');
		tabsContainer.empty();

		// Extract unique sections from meta
		const sections = [];
		for (const def of meta) {
			if (def.section && !sections.includes(def.section))
				sections.push(def.section);
		}

		// Create tab buttons
		sections.forEach((section, index) => {
			const tab = $(`<div class="tab ${index === 0 ? 'selected' : ''}">${section}</div>`);
			tab.on('click', () => this.switchToTab(index));
			tabsContainer.append(tab);
		});
	},

	setupTabSwitching () {
		// Store the options list container
		this.optionsListContainer = this.find('.options-list');
	},

	switchToTab (tabIndex) {
		// Update tab selection
		const tabs = this.find('.tab');
		tabs.removeClass('selected');
		tabs.eq(tabIndex).addClass('selected');

		// Rebuild options for the selected tab
		this.buildTabContent(tabIndex);
	},

	buildTabContent (tabIndex) {
		const { clientOptions } = globals.clientConfig;
		const { options, meta } = clientOptions;

		this.optionsListContainer.empty();

		// Get the section name for this tab
		const sections = [];
		for (const def of meta) {
			if (def.section && !sections.includes(def.section)) 
				sections.push(def.section);
		}
		const selectedSection = sections[tabIndex];

		// Render options for the selected section
		for (const def of meta) {
			// Skip section headers
			if (def.section) continue;
			
			// Skip options that don't belong to the current section
			// We need to find which section this option belongs to
			const optionSection = this.getOptionSection(def, meta);
			if (optionSection !== selectedSection) continue;

			const { key, label, type } = def;
			const value = options[key];
			if (value === undefined) continue;

			const display = this.formatValue(value);
			let item;

			if (type === 'volume') {
				const percentage = value;
				item = $(`
			<div class="item ${key} volume">
				<div class="name">${label}</div>
				<div class="controls">
					<div class="btn decrease">-</div>
					<div class="value-container">
						<div class="progress-container">
							<div class="progress-bar" style="width: ${percentage}%"></div>
						</div>
						<div class="value">${display}</div>
					</div>
					<div class="btn increase">+</div>
				</div>
			</div>
		`);
				item.find('.btn.increase').on('click', () => this.adjustVolume(key, def.delta || 10, def));
				item.find('.btn.decrease').on('click', () => this.adjustVolume(key, -(def.delta || 10), def));
			} else if (type === 'range') {
				const [min, max] = def.range || [0, 100];
				const percentage = ((value - min) / (max - min)) * 100;
				item = $(`
			<div class="item ${key} range">
				<div class="name">${label}</div>
				<div class="controls">
					<div class="btn decrease">-</div>
					<div class="value-container">
						<div class="progress-container">
							<div class="progress-bar" style="width: ${percentage}%"></div>
						</div>
						<div class="value">${display}</div>
					</div>
					<div class="btn increase">+</div>
				</div>
			</div>
		`);
				item.find('.btn.increase').on('click', () => this.adjustRange(key, def.delta || 1, def));
				item.find('.btn.decrease').on('click', () => this.adjustRange(key, -(def.delta || 1), def));
			} else {
				item = $(`
			<div class="item ${key}">
				<div class="name">${label}</div>
				<div class="value">${display}</div>
			</div>
		`);
				item.on('click', () => this.toggleOption(key, def));
			}

			// Add tooltip if specified in meta
			if (def.tooltip) {
				item.attr('tooltip', def.tooltip);
				item.on('mousemove', this.onShowTooltipAuto.bind(this));
				item.on('mouseleave', this.onHideTooltip.bind(this));
			}

			this.optionsListContainer.append(item);
		}
	},

	getOptionSection (optionDef, meta) {
		let currentSection = null;
		
		for (const def of meta) {
			if (def.section)
				currentSection = def.section;
			else if (def === optionDef) 
				return currentSection;
		}
		
		return null;
	},

	formatValue (value) {
		if (typeof value === 'boolean')
			return value ? 'On' : 'Off';
		if (typeof value === 'string')
			return value[0].toUpperCase() + value.slice(1);
		return value;
	},

	toggleOption (key, def) {
		// Check if this option is server-controlled
		if (def.serverControlled)
			this.handleServerControlledOption(key, def);
		else {
			const newValue = config.toggleDynamic(key);
			this.refreshValue(key);

			// Handle debounced event emission
			this.emitOptionEvents(key, def, newValue);
		}
	},

	handleServerControlledOption (key, def) {
		// Get current value and calculate new value
		const currentValue = config.get(key);
		const newValue = typeof currentValue === 'boolean' ? !currentValue : currentValue;

		// Set disabled state on the option element
		const optionElement = this.find(`.item.${key}`);
		optionElement.addClass('disabled');

		// Prepare the data object with the appropriate value field
		const data = { key };
		if (typeof newValue === 'string')
			data.valueString = newValue;
		else if (typeof newValue === 'number')
			data.valueInteger = newValue;
		else if (typeof newValue === 'boolean')
			data.valueBoolean = newValue;

		client.request({
			module: 'optionsManager',
			method: 'setOption',
			data,
			callback: result => {
				optionElement.removeClass('disabled');

				if (result?.success) {
					config.set(key, newValue);
					this.refreshValue(key);
					this.emitOptionEvents(key, def, newValue);
				}
			}
		});
	},

	emitOptionEvents (key, def, value) {
		// Clear any existing debounce timer for this option
		if (this.debounceTimers[key]) {
			clearTimeout(this.debounceTimers[key]);
			delete this.debounceTimers[key];
		}

		// If debounce is enabled, use debounced emission
		if (def.debounceEventEmit) {
			this.debounceTimers[key] = setTimeout(() => {
				this._emitEvents(def, value);
				delete this.debounceTimers[key];
			}, 500);
		} else {
			// Immediate emission (current behavior)
			this._emitEvents(def, value);
		}
	},

	_emitEvents (def, value) {
		// Dispatch one or more events
		if (def.events && Array.isArray(def.events)) {
			for (const e of def.events)
				events.emit(e, value);
		} else if (def.event) 
			events.emit(def.event, value);
	},

	refreshValue (key) {
		const val = this.formatValue(config.get(key));
		this.find(`.item.${key} .value`).html(val);
	},

	adjustVolume (key, delta, def) {
		// Check if this option is server-controlled
		if (def.serverControlled)
			this.handleServerControlledVolumeAdjustment(key, delta, def);
		else {
			const newVolume = Math.max(0, Math.min(100, config.get(key) + delta));
			config.set(key, newVolume);
			this.find(`.item.${key} .value`).html(newVolume);

			// Update the progress bar width
			this.find(`.item.${key} .progress-bar`).css('width', `${newVolume}%`);

			if (def.events && Array.isArray(def.events)) {
				for (const e of def.events)
					events.emit(e, { soundType: key.includes('music') ? 'music' : 'sound', volume: newVolume });
			} else if (def.event)
				events.emit(def.event, { soundType: key.includes('music') ? 'music' : 'sound', volume: newVolume });
		}
	},

	handleServerControlledVolumeAdjustment (key, delta, def) {
		// Get current value and calculate new value
		const currentValue = config.get(key);
		const newValue = Math.max(0, Math.min(100, currentValue + delta));

		// Set disabled state on the option element
		const optionElement = this.find(`.item.${key}`);
		optionElement.addClass('disabled');

		// Prepare the data object with the appropriate value field
		const data = { key, valueInteger: newValue };

		// Make the client.request call
		client.request({
			module: 'optionsManager',
			method: 'setOption',
			data: data,
			callback: ({ result }) => {
				// Remove disabled state
				optionElement.removeClass('disabled');

				// Only update the client UI if the request was successful
				if (result && result.success) {
					config.set(key, newValue);
					this.find(`.item.${key} .value`).html(newValue);
					this.find(`.item.${key} .progress-bar`).css('width', `${newValue}%`);

					// Emit events for volume changes
					if (def.events && Array.isArray(def.events)) {
						for (const e of def.events)
							events.emit(e, { soundType: key.includes('music') ? 'music' : 'sound', volume: newValue });
					} else if (def.event)
						events.emit(def.event, { soundType: key.includes('music') ? 'music' : 'sound', volume: newValue });
				}
			}
		});
	},

	adjustRange (key, delta, def) {
		// Check if this option is server-controlled
		if (def.serverControlled)
			this.handleServerControlledRangeAdjustment(key, delta, def);
		else {
			const [min, max] = def.range || [0, 100];
			const currentValue = config.get(key);
			const newValue = Math.max(min, Math.min(max, currentValue + delta));

			config.set(key, newValue);
			this.refreshValue(key);
			this.updateRangeProgress(key, newValue, def);
			this.emitOptionEvents(key, def, newValue);
		}
	},

	handleServerControlledRangeAdjustment (key, delta, def) {
		// Get current value and calculate new value
		const currentValue = config.get(key);
		const [min, max] = def.range || [0, 100];
		const newValue = Math.max(min, Math.min(max, currentValue + delta));

		// Set disabled state on the option element
		const optionElement = this.find(`.item.${key}`);
		optionElement.addClass('disabled');

		// Prepare the data object with the appropriate value field
		const data = { key, valueInteger: newValue };

		// Make the client.request call
		client.request({
			module: 'optionsManager',
			method: 'setOption',
			data: data,
			callback: ({ result }) => {
				// Remove disabled state
				optionElement.removeClass('disabled');

				// Only update the client UI if the request was successful
				if (result && result.success) {
					config.set(key, newValue);
					this.refreshValue(key);
					this.updateRangeProgress(key, newValue, def);
					this.emitOptionEvents(key, def, newValue);
				}
			}
		});
	},

	updateRangeProgress (key, value, def) {
		const [min, max] = def.range || [0, 100];
		const percentage = ((value - min) / (max - min)) * 100;
		this.find(`.item.${key} .progress-bar`).css('width', `${percentage}%`);
	},

	onAfterShow () {
		this.build();
	},

	build () {
		const { options, meta } = globals.clientConfig.clientOptions;
		for (const key in options) {
			const val = this.formatValue(options[key]);
			this.find(`.item.${key} .value`).html(val);
			
			// Update progress bars for range and volume items
			const def = meta.find(m => m.key === key && (m.type === 'range' || m.type === 'volume'));
			if (def) {
				if (def.type === 'range')
					this.updateRangeProgress(key, options[key], def);
				else if (def.type === 'volume') {
					// Volume is 0-100, so percentage is the value
					const percentage = options[key];
					this.find(`.item.${key} .progress-bar`).css('width', `${percentage}%`);
				}
			}
		}
	},

	afterHide () {
		// Clear any pending debounce timers
		Object.keys(this.debounceTimers).forEach(key => {
			clearTimeout(this.debounceTimers[key]);
		});
		this.debounceTimers = {};

		events.emit('onCloseOptions');
	},

	onUiKeyDown (keyEvent) {
		const { key } = keyEvent;

		if (key === 'v') {
			config.toggle('showNames');

			events.emit('onToggleNameplates', config.get('showNames'));
		}
	},

	onShowTooltipAuto: function ({ currentTarget, originalEvent }) {
		const tooltipPos = {
			x: originalEvent.clientX + 24,
			y: originalEvent.clientY
		};

		const tooltip = $(currentTarget).attr('tooltip') ?? 'No Tooltip';

		events.emit('onShowTooltip', tooltip, currentTarget, tooltipPos);
	},

	onHideTooltip: function (e) {
		events.emit('onHideTooltip', e.currentTarget);
	}
};
