package edu.stanford.hivdb.ebv;

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.tuple.Pair;
import org.junit.Test;

import edu.stanford.hivdb.sequences.AlignedGeneSeq;
import edu.stanford.hivdb.sequences.AlignedSequence;
import edu.stanford.hivdb.sequences.Aligner;
import edu.stanford.hivdb.sequences.Sequence;
import edu.stanford.hivdb.utilities.FastaUtils;
import edu.stanford.hivdb.viruses.Gene;

public class SEVTest {

	private static final String REF_FRAGMENT = "Gulu::NC_006432.1";
	private static final SEV sev = SEV.getInstance();

	private static Map<String, List<Pair<Long, Long>>> getRefRanges() {
		return sev.getAlignmentConfig().getConfigField("refRanges");
	}

	private static String getRefSequence() {
		Map<String, String> refSequences = sev.getAlignmentConfig().getConfigField("refSequence");
		return refSequences.get(REF_FRAGMENT);
	}

	@Test
	public void testRefRangesMatchGeneSize() {
		Map<String, List<Pair<Long, Long>>> refRanges = getRefRanges();
		for (Gene<SEV> gene : sev.getGenes(sev.getMainStrain())) {
			long numNAs = refRanges.get(gene.getName()).stream()
				.mapToLong(range -> range.getRight() - range.getLeft() + 1)
				.sum();
			assertEquals(gene.getName(), gene.getAASize() * 3L, numNAs);
		}
	}

	/**
	 * A stop codon which is not sequenced or is mutated must not be
	 * reported as a mutation beyond the end of the gene.
	 */
	@Test
	public void testChangedStopCodons() {
		String refSequence = getRefSequence();
		for (Gene<SEV> gene : sev.getGenes(sev.getMainStrain())) {
			List<Pair<Long, Long>> ranges = getRefRanges().get(gene.getName());
			int geneEnd = ranges.get(ranges.size() - 1).getRight().intValue();
			for (String codon : List.of("NNN", "TAC")) {
				String header = gene.getName() + " " + codon;
				AlignedSequence<SEV> aligned = Aligner.getInstance(sev).align(new Sequence(
					header,
					refSequence.substring(0, geneEnd) + codon + refSequence.substring(geneEnd + 3)
				));
				AlignedGeneSeq<SEV> geneSeq = aligned.getAlignedGeneSequence(gene);
				assertEquals(header, 1, geneSeq.getFirstAA());
				assertEquals(header, gene.getAASize(), geneSeq.getLastAA());
				assertEquals(
					header, List.of(),
					geneSeq.getMutations().stream()
						.map(mut -> mut.getHumanFormat())
						.collect(Collectors.toList())
				);
			}
		}
	}

	/**
	 * Genes on both sides of a long gap must be kept. Without --no-long-join,
	 * minimap2 2.19 and later lose NP and the first half of this part of L.
	 */
	@Test
	public void testLongGap() throws IOException {
		List<Sequence> parts;
		try (InputStream stream = SEVTest.class.getResourceAsStream("/sequences/MW797176-NP-L.fasta")) {
			parts = FastaUtils.readStream(stream);
		}
		AlignedSequence<SEV> aligned = Aligner.getInstance(sev).align(new Sequence(
			"MW797176.1 NP + gap + L",
			parts.get(0).getSequence() + "N".repeat(8891) + parts.get(1).getSequence()
		));
		assertTrue(aligned.getDiscardedGenes().isEmpty());
		AlignedGeneSeq<SEV> geneNP = aligned.getAlignedGeneSequence("NP");
		assertEquals(92, geneNP.getFirstAA());
		assertEquals(436, geneNP.getLastAA());
		AlignedGeneSeq<SEV> geneL = aligned.getAlignedGeneSequence("L");
		assertEquals(1, geneL.getFirstAA());
		assertEquals(898, geneL.getLastAA());
	}
}
