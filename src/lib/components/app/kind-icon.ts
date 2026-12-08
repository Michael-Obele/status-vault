import FileIcon from '@lucide/svelte/icons/file';
import ImageIcon from '@lucide/svelte/icons/image';
import MicIcon from '@lucide/svelte/icons/mic';
import PlayIcon from '@lucide/svelte/icons/play';
import type { StatusKind } from '#lib/types';

/** One icon per status kind, shared by the thumbnail and saved-card surfaces. */
export function kindIcon(kind: StatusKind) {
	switch (kind) {
		case 'video':
			return PlayIcon;
		case 'audio':
			return MicIcon;
		case 'image':
			return ImageIcon;
		default:
			return FileIcon;
	}
}
