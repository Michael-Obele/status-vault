import { describe, expect, it } from 'vitest';
import { ERROR_CATALOGUE, errorCode, toAppError } from './errors';

describe('error mapping', () => {
	it('reads a stable native code', () => {
		expect(errorCode({ code: 'FOLDER_NOT_GRANTED' })).toBe('FOLDER_NOT_GRANTED');
	});
	it('falls back to INTERNAL for unknown or missing codes', () => {
		expect(errorCode({ code: 'SOMETHING_ELSE' })).toBe('INTERNAL');
		expect(errorCode(new Error('boom'))).toBe('INTERNAL');
		expect(errorCode(null)).toBe('INTERNAL');
	});
	it('maps every catalogue entry to copy', () => {
		for (const code of Object.keys(ERROR_CATALOGUE)) {
			const mapped = toAppError({ code });
			expect(mapped.code).toBe(code);
			expect(mapped.title.length).toBeGreaterThan(0);
		}
	});
	it('never leaks a raw exception message', () => {
		const mapped = toAppError(new Error('java.lang.NullPointerException at Foo.kt:12'));
		expect(mapped.title).toBe('Something went wrong');
		expect(mapped.body).not.toContain('NullPointerException');
	});
});
