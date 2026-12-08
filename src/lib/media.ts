import type { StatusKind } from './types';

export function kindLabel(kind: StatusKind): string {
	switch (kind) {
		case 'image':
			return 'Photo';
		case 'video':
			return 'Video';
		case 'audio':
			return 'Voice note';
		default:
			return 'File';
	}
}

export function kindArticle(kind: StatusKind): string {
	switch (kind) {
		case 'image':
			return 'Photo status';
		case 'video':
			return 'Video status';
		case 'audio':
			return 'Voice status';
		default:
			return 'Status file';
	}
}
