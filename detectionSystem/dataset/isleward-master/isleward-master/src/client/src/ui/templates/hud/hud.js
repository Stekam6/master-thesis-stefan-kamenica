import events from '../../../js/system/events';
import template from './template.html?raw';
import './styles.css';
import client from '../../../js/system/client';
import renderItem from '../../shared/renderItem';

export default {
	tpl: template,

	stats: null,
	items: null,

	quickItems: [null, null],

	postRender () {
		this.onEvent('onGetStats', this.events.onGetStats.bind(this));
		this.onEvent('onGetPortrait', this.events.onGetPortrait.bind(this));
		this.onEvent('onGetItems', this.events.onGetItems.bind(this));
		this.onEvent('onDestroyItems', this.events.onDestroyItems.bind(this));
		this.onEvent('onCanvasKeyDown', this.events.onCanvasKeyDown.bind(this));

		this.find('.quickItem')
			.on('click', this.useQuickItem.bind(this));
	},

	build () {
		let stats = this.stats;

		let boxes = this.find('.statBox');

		[
			stats.hp / stats.hpMax,
			stats.mana / stats.manaMax,
			stats.xp / stats.xpMax
		].forEach((s, i) => boxes.eq(i).find('div:first-child').width(Math.max(0, Math.min(100, ~~(s * 100))) + '%'));

		this.find('.statManaReserve').width(Math.max(0, Math.min(100, ~~(stats.manaReservePercent * 100))) + '%');

		boxes.eq(0).find('.text').html(Math.floor(stats.hp) + '/' + ~~stats.hpMax);
		boxes.eq(1).find('.text').html(Math.floor(stats.mana) + '/' + ~~stats.manaMax);
		boxes.eq(2).find('.text').html('level: ' + stats.level);
	},

	useQuickItem (slot) {
		const quickItem = this.quickItems[slot];
		if (!quickItem)
			return;

		events.emit('onHideItemTooltip', quickItem);
		events.emit('onUseQuickItem', quickItem);

		client.request({
			cpn: 'player',
			method: 'performAction',
			data: {
				cpn: 'equipment',
				method: 'useQuickSlot',
				data: { slot }
			}
		});
	},

	update () {
		if (!this.items)
			return;

		// Update cooldown for both quickslots
		for (let slot = 0; slot < 2; slot++) {
			const quickItem = this.quickItems[slot];
			if (!quickItem)
				continue;

			const quickItemBox = this.find(`.quickItemBox[slot="${slot}"]`);
			const cooldownEl = quickItemBox.find('.cooldown');

			if (!quickItem.cd) {
				cooldownEl.css({ width: '0%' });
				continue;
			}

			let elapsed = quickItem.cdMax - quickItem.cd;
			let width = 1 - (elapsed / quickItem.cdMax);
			if (width <= 0)
				width = 0;

			width = Math.ceil((width * 100) / 4) * 4;

			cooldownEl.css({ width: width + '%' });
		}
	},

	events: {
		onGetStats (stats) {
			this.stats = stats;
			this.build();
		},

		onGetPortrait (portrait) {
			let spritesheet = portrait.spritesheet || '../../../images/portraitIcons.png';

			let x = portrait.x * -64;
			let y = portrait.y * -64;

			this.find('.portrait')
				.css({
					background: 'url("' + spritesheet + '") ' + x + 'px ' + y + 'px',
					visibility: 'visible'
				});
		},

		onDestroyItems (itemIds) {
			// Check each quickslot and clear if the destroyed item was in that slot
			for (let slot = 0; slot < 2; slot++) {
				const quickItem = this.quickItems[slot];
				if (quickItem && itemIds.includes(quickItem.id)) {
					const quickItemBox = this.find(`.quickItemBox[slot="${slot}"]`);
					const quickItemEl = quickItemBox.find('.quickItem');

					// Hide the quickslot
					quickItemEl.hide();
					quickItemBox.find('.icon').css('background', '');

					// Remove tooltip and clear the slot
					events.emit('onHideItemTooltip', quickItem);
					quickItemEl.removeData('item');
					this.quickItems[slot] = null;
				}
			}
		},

		onGetItems (items) {
			this.items = items;

			// Clear both quickslots first
			for (let slot = 0; slot < 2; slot++) {
				const quickItemBox = this.find(`.quickItemBox[slot="${slot}"]`);
				const quickItemEl = quickItemBox.find('.quickItem');

				// Hide the quickslot if no item
				quickItemEl.hide();
				quickItemBox.find('.icon').css('background', '');

				// Remove tooltip for old item
				const oldItem = quickItemEl.data('item');
				if (oldItem) {
					events.emit('onHideItemTooltip', oldItem);
					quickItemEl.removeData('item');
				}
			}

			// Process items and assign to correct quickslots
			items.forEach(item => {
				if (_.has(item, 'quickSlot') && item.quickSlot >= 0 && item.quickSlot < 2) {
					const slot = item.quickSlot;
					const quickItemBox = this.find(`.quickItemBox[slot="${slot}"]`);
					const quickItemEl = quickItemBox.find('.quickItem').show();

					// Render the item in the correct slot
					const itemEl = renderItem(null, item, quickItemEl, !window.isMobile);

					if (window.isMobile)
						itemEl.on('touchstart', this.useQuickItem.bind(this, item.quickSlot));
					else
						itemEl.on('click', this.useQuickItem.bind(this, item.quickSlot));

					// Update the quickItems array
					this.quickItems[slot] = item;

					// Set item data
					itemEl.data('item', item);
				}
			});
		},

		onCanvasKeyDown (keyEvent) {
			const { key, consumed } = keyEvent;

			if (consumed)
				return;

			if (key === 'r')
				this.useQuickItem(0);
			else if (key === 'f')
				this.useQuickItem(1);
		}
	}
};
