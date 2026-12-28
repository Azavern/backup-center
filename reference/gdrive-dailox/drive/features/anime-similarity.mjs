// Fungsi ini milik Veo — logikanya tidak diubah, cuma ditambah "export".
export function similarity(a, b) {
	if (typeof a !== 'string' || typeof b !== 'string') {
		throw new TypeError('Kedua input harus berupa string')
	}

	if (a === b) return 100
	if (!a.length && !b.length) return 100
	a = a.toLowerCase()
	b = b.toLowerCase()

	const matrix = Array.from(
		{ length: b.length + 1 },
		(_, i) => Array(a.length + 1).fill(0)
	)

	for (let i = 0; i <= b.length; i++) matrix[i][0] = i
	for (let j = 0; j <= a.length; j++) matrix[0][j] = j

	for (let i = 1; i <= b.length; i++) {
		for (let j = 1; j <= a.length; j++) {
			const cost = b[i - 1] === a[j - 1]
				? 0
				: 1

			matrix[i][j] = Math.min(
				matrix[i - 1][j] + 1,     // hapus
				matrix[i][j - 1] + 1,     // tambah
				matrix[i - 1][j - 1] + cost // ganti
			)
		}
	}

	const distance = matrix[b.length][a.length]
	const maxLength = Math.max(a.length, b.length)

	return ((1 - distance / maxLength) * 100)
}
