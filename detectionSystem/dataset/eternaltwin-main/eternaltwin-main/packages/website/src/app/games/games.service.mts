import { Injectable } from "@angular/core";

export interface Game {
  id: string;
  cover: string;
  properName: string;
}

@Injectable({
  providedIn: "root"
})



export class GamesService {
  private games: Record<string, Omit<Game, "id">> = {
    eternalfest: {
      cover: "./assets/box_eternalfest.png",
      properName: "Hammerfest",
    },
    neoparc: {
      cover: "./assets/box_neoparc.png",
      properName: "Dinoparc",
    },
    mush: {
      cover: "./assets/box_mush.png",
      properName: "Mush",
    },
    hordes: {
      cover: "./assets/box_myhordes.png",
      properName: "Hordes",
    },
    quiz: {
      cover: "./assets/box_studioquiz.png",
      properName: "Studio Quiz",
    },
    labrute: {
      cover: "./assets/box_labrute.png",
      properName: "La Brute",
    },
    elbruto: {
      cover: "./assets/box_labrute.png",
      properName: "El Bruto",
    },
    epopotamo: {
      cover: "./assets/box_cover_ft_wip.svg",
      properName: "Popotamo",
    },
    drpg: {
      cover: "./assets/box_dinorpg.png",
      properName: "Dino RPG",
    },
    kingdom: {
      cover: "./assets/box_kingdom.png",
      properName: "Kingdom",
    },
    dinocard: {
      cover: "./assets/box_cover_ft_wip.svg",
      properName: "Dinocard",
    },
    ab: {
      cover: "./assets/box_alphabounce.png",
      properName: "Alphabounce",
    },
    hotel: {
      cover: "./assets/box_croquemotel.png",
      properName: "CroqueMotel",
    },
    fever: {
      cover: "./assets/box_fever.png",
      properName: "Fever",
    },
    teacher: {
      cover: "./assets/box_teacherstory.png",
      properName: "Teacher Story",
    },
    ark: {
      cover: "./assets/box_arkadeo.png",
      properName: "Arkadeo",
    },
    kk: {
      cover: "./assets/box_kadokado.png",
      properName: "Kadokado"
    },
    minitroopers: {
      cover: "./assets/box_minitroopers.png",
      properName: "Mini Troopers",
    },
    snake: {
      cover: "./assets/box_snake.png",
      properName: "Snake"
    },
    odyssey: {
      cover: "./assets/box_odyssey.png",
      properName: "Odyssey"
    },
    na: {
      cover: "./assets/box_na.png",
      properName: "Naturalchimie",
    },
    intrusion: {
      cover: "./assets/box_intrusion.png",
      properName: "Intrusion",
    },
    majority: {
      cover: "./assets/box_majority.png",
      properName: "Majority !",
    },
    _mb2: {
      cover: "./assets/box_mb2.png",
      properName: "Motion Ball",
    },
    kube: {
      cover: "./assets/box_kube.png",
      properName: "Kube",
    },
    ucf: {
      cover: "./assets/box_ucf.png",
      properName: "Uppercup Football",
    },
    monsterhotel: {
      cover: "./assets/box_monsterhotel.png",
      properName: "Monster Hotel",
    },
    streetwriter: {
      cover: "./assets/box_streetwriter.png",
      properName: "Street Writer",
    },
    rfj: {
      cover: "./assets/box_rfj.png",
      properName: "Rockfaller",
    }
  };

  getAll(): Game[] {
    return Object.entries(this.games).map(([id, { cover, properName }]) => ({
      id,
      cover,
      properName,
    }));
  }

  getCover(id: string): string {
    return this.games[id]?.cover;
  }

  getProperName (id: string): string {
    return this.games[id]?.properName;
  }
}
