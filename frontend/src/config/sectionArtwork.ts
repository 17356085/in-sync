import reading from '@/assets/images/mascots/mascot-duo-reading.webp'
import audio from '@/assets/images/sections/audio.webp'
import coding from '@/assets/images/sections/coding.webp'
import dessert from '@/assets/images/sections/dessert.webp'
import food from '@/assets/images/sections/food.webp'
import games from '@/assets/images/sections/games.webp'
import models from '@/assets/images/sections/models.webp'
import mystery from '@/assets/images/sections/mystery.webp'
import photography from '@/assets/images/sections/photography.webp'
import racing from '@/assets/images/sections/racing.webp'

const artworkBySlug = new Map<string, string>([
  ['literature', reading], ['reading', reading], ['manga', reading],
  ['street-landscape', photography], ['photo-gear', photography],
  ['mystery', mystery],
  ['regional-food', food], ['home-cooking', food], ['foodie', food], ['food', food],
  ['coffee-dessert', dessert],
  ['sim-racing', racing], ['rally-touring', racing], ['endurance-racing', racing],
  ['f1-paddock', racing], ['motorsport', racing], ['f1', racing],
  ['figures', models], ['model', models],
  ['acg-music', audio], ['voice-actor', audio], ['music', audio],
  ['coding', coding], ['tech', coding],
  ['game', games], ['anime', games],
])

export function sectionArtwork(slug?: string): string | undefined {
  return slug ? artworkBySlug.get(slug) : undefined
}
