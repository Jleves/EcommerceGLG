import { ImageGalleryManager } from '../../components/ImageGalleryManager.jsx'
import { deleteComboImage, listComboImages, reorderComboImages, setPrimaryComboImage, uploadComboImage } from '../services/comboService.js'

const operations = {
  list: listComboImages,
  upload: uploadComboImage,
  setPrimary: setPrimaryComboImage,
  reorder: reorderComboImages,
  remove: deleteComboImage,
}

export function ComboImageManager({ combo, onClose }) {
  return <ImageGalleryManager item={combo} itemType="combo" operations={operations} onClose={onClose} />
}
