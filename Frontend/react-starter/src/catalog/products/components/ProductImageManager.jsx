import { ImageGalleryManager } from '../../components/ImageGalleryManager.jsx'
import { deleteProductImage, listProductImages, reorderProductImages, setPrimaryProductImage, uploadProductImage } from '../services/productService.js'

const operations = {
  list: (id, options) => listProductImages(id, options),
  upload: (id, file) => uploadProductImage(id, file),
  setPrimary: (id, imageId) => setPrimaryProductImage(id, imageId),
  reorder: (id, imageIds) => reorderProductImages(id, imageIds),
  remove: (id, imageId) => deleteProductImage(id, imageId),
}

export function ProductImageManager({ product, onClose }) {
  return <ImageGalleryManager item={product} itemType="producto" operations={operations} onClose={onClose} />
}
