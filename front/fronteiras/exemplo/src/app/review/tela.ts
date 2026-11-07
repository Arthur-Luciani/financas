// tela importando outra tela: tela-nao-importa-outra-tela; importar shared/ é permitido
import { formato } from '../shared/formato';
import { regra } from '../rule/a';

export const tela = (): string => formato(1) + regra();
