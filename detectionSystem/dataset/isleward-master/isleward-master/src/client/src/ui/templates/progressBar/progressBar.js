import tpl from './template.html?raw';
import tplBar from './templateBar.html?raw';
import './styles.css';

export default {
	tpl,

	bars: [],

	postRender () {
		this.onEvent('onShowProgress', this.onShowProgress.bind(this));
		this.onEvent('onRezone', this.onRezone.bind(this));
	},

	onRezone () {
		this.bars.forEach(bar => {
			bar.el.remove();
		});

		this.bars.length = 0;
	},

	onShowProgress (text, percentage) {
		let bar = this.bars.find(b => {
			return (b.text === text);
		});

		if (bar) {
			if (percentage >= 100) {
				bar.el.remove();
				_.spliceWhere(this.bars, b => b === bar);
			} else
				bar.el.find('.bar').css('width', percentage + '%');
		} else if (percentage < 100) {
			bar = $(tplBar).appendTo(this.el);
			bar.find('.bar').css('width', percentage + '%');
			bar.find('.text').html(text);

			this.bars.push({
				text,
				el: bar
			});
		}
	}
};
