import { describe, expect, it } from 'vitest';
import { deepLinkTarget } from './links';

describe('deepLinkTarget', () => {
	it('maps the custom scheme onto in-app routes', () => {
		expect(deepLinkTarget('statussaver://statuses?new=1')).toBe('/statuses?new=1');
		expect(deepLinkTarget('statussaver://saved')).toBe('/saved');
		expect(deepLinkTarget('statussaver:///settings')).toBe('/settings');
		expect(deepLinkTarget('statussaver://viewer/abc%20123')).toBe('/viewer/abc%20123');
	});

	it('rejects unknown routes and other schemes', () => {
		expect(deepLinkTarget('statussaver://https://evil.example')).toBeNull();
		expect(deepLinkTarget('statussaver://admin')).toBeNull();
		expect(deepLinkTarget('statussaver://viewer/a/b')).toBeNull();
		expect(deepLinkTarget('https://example.com/statuses')).toBeNull();
		expect(deepLinkTarget('not a url')).toBeNull();
	});
});
