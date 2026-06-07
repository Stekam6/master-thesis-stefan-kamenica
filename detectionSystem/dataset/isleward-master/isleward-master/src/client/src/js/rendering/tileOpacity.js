import globals from '../system/globals';

export default {
	getOffsetAndSheet (tile) {
		const { clientConfig: { atlasTextureDimensions, atlasTextures } } = globals;

		let offset = 0;
		let sheetName = null;

		let aLen = atlasTextures.length;
		for (let i = 0; i < aLen; i++) {
			sheetName = atlasTextures[i];

			const dimensions = atlasTextureDimensions[sheetName];
			const spriteCount = dimensions.w * dimensions.h;

			if (offset + spriteCount > tile)
				break;

			offset += spriteCount;
		}

		return {
			offset,
			sheetName
		};
	},

	getCellInAtlas (cell, sheetName) {
		const { clientConfig: { atlasTextureDimensions, atlasTextures } } = globals;

		const indexInAtlas = atlasTextures.indexOf(sheetName);

		let offset = 0;

		for (let i = 0; i < indexInAtlas; i++) {
			const dimensions = atlasTextureDimensions[atlasTextures[i]];
			const spriteCount = dimensions.w * dimensions.h;

			offset += spriteCount;
		}

		return cell + offset;
	},

	map (tile) {
		const { clientConfig: { tileOpacities } } = globals;

		const { offset, sheetName } = this.getOffsetAndSheet(tile);
		const mappedTile = tile - offset;

		const opacityConfig = tileOpacities[sheetName] || tileOpacities.default;

		let alpha = opacityConfig.default;
		const tileConfig = opacityConfig[mappedTile];
		if (tileConfig)
			return tileConfig;

		const range = opacityConfig.ranges?.[mappedTile];
		if (range) {
			alpha = range[0] + (Math.random() * (range[1] - range[0]));

			return alpha;
		}
		
		if (opacityConfig.min !== undefined)
			alpha = opacityConfig.min + (Math.random() * opacityConfig.maxAdd);

		return alpha;
	},

	canFlip (tile) {
		const { clientConfig: { tilesNoFlip } } = globals;

		const { offset, sheetName } = this.getOffsetAndSheet(tile);
		const mappedTile = tile - offset;

		const noFlipTiles = tilesNoFlip[sheetName];
		if (!noFlipTiles)
			return true;

		return !noFlipTiles.includes(mappedTile);
	},

	allowWater (tile) {
		const { clientConfig: { tilesAllowWater } } = globals;

		const { offset, sheetName } = this.getOffsetAndSheet(tile);
		const mappedTile = tile - offset;

		const allowWaterTiles = tilesAllowWater[sheetName];
		if (!allowWaterTiles)
			return false;

		return allowWaterTiles.includes(mappedTile);
	}
};
