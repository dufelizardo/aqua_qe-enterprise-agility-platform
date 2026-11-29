package br.com.aquaqe.platform.audit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import br.com.aquaqe.platform.events.EventConsumer;
import br.com.aquaqe.platform.events.EventEnvelope;
import tools.jackson.databind.ObjectMapper;

/**
 * Trilha de auditoria (SAD 7.5; SSD 9): consumidor único da outbox, só inserção, encadeado por hash. O {@code hash} é o
 * SHA-256 de {@code prev_hash} concatenado com a forma canônica do registro (campos em ordem fixa, JSON sem espaços e com
 * chaves ordenadas); o primeiro registro usa 64 zeros. Um mesmo {@code eventId} não grava dois registros.
 */
@Component
class AuditTrail implements EventConsumer {

	static final String GENESIS = "0".repeat(64);

	private final JdbcClient jdbc;
	private final ObjectMapper json;

	AuditTrail(JdbcClient jdbc, ObjectMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/** A trilha não aceita lacuna: se falha, o repassador para e alerta (REV-03); nunca vai para a fila de falhas. */
	@Override
	public boolean critical() {
		return true;
	}

	@Override
	public void accept(EventEnvelope event) {
		boolean known = jdbc.sql("select exists (select 1 from audit.audit_event where event_id = :id)")
			.param("id", event.eventId()).query(Boolean.class).single();
		if (known) {
			return; // reentrega (ADR-06)
		}
		String prev = jdbc.sql("select hash from audit.audit_event order by sequence desc limit 1")
			.query(String.class).optional().orElse(GENESIS);
		Record record = new Record(event.eventId(), event.occurredAt(), event.actorId(), event.type(),
			event.aggregate().type(), event.aggregate().id(), event.aggregate().key(), event.before(), event.after(),
			event.correlationId());
		jdbc.sql("""
				insert into audit.audit_event (event_id, occurred_at, actor_id, action, target_type, target_id, target_key,
				  before, after, correlation_id, prev_hash, hash)
				values (:event, :at, :actor, :action, :type, :target, :key, cast(:before as jsonb), cast(:after as jsonb),
				  :correlation, :prev, :hash)
				""")
			.param("event", record.eventId()).param("at", java.sql.Timestamp.from(record.occurredAt()))
			.param("actor", record.actorId()).param("action", record.action()).param("type", record.targetType())
			.param("target", record.targetId()).param("key", record.targetKey())
			.param("before", record.before() == null ? null : json.writeValueAsString(record.before()))
			.param("after", record.after() == null ? null : json.writeValueAsString(record.after()))
			.param("correlation", record.correlationId()).param("prev", prev).param("hash", hash(prev, record))
			.update();
	}

	/**
	 * Recalcula a cadeia inteira e devolve o primeiro registro inconsistente (hash que não confere ou elo com o anterior
	 * quebrado), se houver (SSD 3.10).
	 */
	Verification verify() {
		List<Stored> rows = load(null, null);
		// Âncoras (#8): o hash guardado em cada âncora tem de ser o do registro daquela sequência.
		List<Anchor> anchors = anchors();
		Map<Long, String> hashes = new java.util.HashMap<>();
		rows.forEach(row -> hashes.put(row.sequence(), row.hash()));
		Long anchorMismatch = anchors.stream().filter(a -> !a.hash().equals(hashes.get(a.sequence())))
			.map(Anchor::sequence).findFirst().orElse(null);
		String expectedPrev = GENESIS;
		for (Stored row : rows) {
			if (!row.prevHash().equals(expectedPrev) || !row.hash().equals(hash(row.prevHash(), row.record()))) {
				return new Verification(false, rows.size(), row.sequence(), anchors.size(), anchorMismatch);
			}
			expectedPrev = row.hash();
		}
		return new Verification(anchorMismatch == null, rows.size(), null, anchors.size(), anchorMismatch);
	}

	/** Limite de registros numa exportação: acima dele, pede um período menor. */
	static final int EXPORT_LIMIT = 100_000;

	/**
	 * Trecho contíguo da trilha para exportar (#110): do primeiro registro com {@code occurredAt >= from} ao último com
	 * {@code occurredAt < to}, pela sequência, para a cadeia poder ser conferida fora do sistema a partir do
	 * {@code prevHash} do primeiro. Traz a verificação do trecho (elos e hashes) e as âncoras dentro dele.
	 */
	Segment segment(Instant from, Instant to) {
		Long first = jdbc.sql("select min(sequence) from audit.audit_event where occurred_at >= :from")
			.param("from", java.sql.Timestamp.from(from)).query(Long.class).optional().orElse(null);
		Long last = jdbc.sql("select max(sequence) from audit.audit_event where occurred_at < :to")
			.param("to", java.sql.Timestamp.from(to)).query(Long.class).optional().orElse(null);
		if (first == null || last == null || first > last) {
			return new Segment(null, null, List.of(), List.of(), new SegmentCheck(true, 0, null));
		}
		if (last - first + 1 > EXPORT_LIMIT) {
			throw new SegmentTooLarge(last - first + 1);
		}
		List<Stored> rows = load(first, last);
		String expectedPrev = jdbc.sql("select hash from audit.audit_event where sequence < :first order by sequence desc limit 1")
			.param("first", first).query(String.class).optional().orElse(GENESIS);
		Long inconsistent = null;
		for (Stored row : rows) {
			if (!row.prevHash().equals(expectedPrev) || !row.hash().equals(hash(row.prevHash(), row.record()))) {
				inconsistent = row.sequence();
				break;
			}
			expectedPrev = row.hash();
		}
		long firstSeq = first;
		long lastSeq = last;
		List<Anchor> anchors = anchors().stream().filter(a -> a.sequence() >= firstSeq && a.sequence() <= lastSeq).toList();
		List<Exported> items = rows.stream().map(row -> new Exported(row.sequence(), row.record().eventId(),
			row.record().occurredAt(), row.record().actorId(), row.record().action(), row.record().targetType(),
			row.record().targetId(), row.record().targetKey(), row.record().before(), row.record().after(),
			row.record().correlationId(), row.prevHash(), row.hash())).toList();
		return new Segment(first, last, items, anchors, new SegmentCheck(inconsistent == null, rows.size(), inconsistent));
	}

	private List<Stored> load(Long first, Long last) {
		return jdbc.sql("""
				select sequence, event_id, occurred_at, actor_id, action, target_type, target_id, target_key,
				       before::text as before, after::text as after, correlation_id, prev_hash, hash
				  from audit.audit_event
				 where (cast(:first as bigint) is null or sequence >= cast(:first as bigint))
				   and (cast(:last as bigint) is null or sequence <= cast(:last as bigint))
				 order by sequence
				""")
			.param("first", first).param("last", last)
			.query((rs, n) -> new Stored(rs.getLong("sequence"), new Record(rs.getObject("event_id", UUID.class),
				rs.getObject("occurred_at", OffsetDateTime.class).toInstant(), rs.getObject("actor_id", UUID.class),
				rs.getString("action"), rs.getString("target_type"), rs.getObject("target_id", UUID.class),
				rs.getString("target_key"), map(rs.getString("before")), map(rs.getString("after")),
				rs.getString("correlation_id")), rs.getString("prev_hash"), rs.getString("hash")))
			.list();
	}

	/** Âncoras gravadas, das mais antigas. */
	List<Anchor> anchors() {
		return jdbc.sql("select sequence, hash, anchored_at from audit.hash_anchor order by sequence")
			.query((rs, n) -> new Anchor(rs.getLong("sequence"), rs.getString("hash"),
				rs.getObject("anchored_at", OffsetDateTime.class).toInstant()))
			.list();
	}

	/**
	 * Grava a âncora do último registro, se a trilha cresceu desde a anterior, e a escreve no log estruturado, que pode ir
	 * para fora do banco (#8). @return a âncora nova, ou vazio se não havia o que ancorar
	 */
	java.util.Optional<Anchor> anchor() {
		java.util.Optional<Anchor> last = jdbc.sql("""
				select sequence, hash from audit.audit_event
				 where sequence > coalesce((select max(sequence) from audit.hash_anchor), 0)
				 order by sequence desc limit 1
				""")
			.query((rs, n) -> new Anchor(rs.getLong("sequence"), rs.getString("hash"), Instant.now()))
			.optional();
		last.ifPresent(a -> {
			jdbc.sql("insert into audit.hash_anchor (sequence, hash) values (:sequence, :hash) on conflict do nothing")
				.param("sequence", a.sequence()).param("hash", a.hash()).update();
			ANCHOR_LOG.info("audit_anchor sequence={} hash={}", a.sequence(), a.hash());
		});
		return last;
	}

	private static final org.slf4j.Logger ANCHOR_LOG = org.slf4j.LoggerFactory.getLogger("aquaqe.audit.anchor");

	String hash(String prev, Record record) {
		List<Object> canonical = new ArrayList<>();
		canonical.add(record.eventId().toString());
		canonical.add(record.occurredAt().toString());
		canonical.add(record.actorId() == null ? null : record.actorId().toString());
		canonical.add(record.action());
		canonical.add(record.targetType());
		canonical.add(record.targetId() == null ? null : record.targetId().toString());
		canonical.add(record.targetKey());
		canonical.add(sorted(record.before()));
		canonical.add(sorted(record.after()));
		canonical.add(record.correlationId());
		try {
			MessageDigest sha = MessageDigest.getInstance("SHA-256");
			byte[] digest = sha.digest((prev + json.writeValueAsString(canonical)).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Chaves em ordem alfabética, recursivamente: a mesma forma na gravação e na verificação. */
	@SuppressWarnings("unchecked")
	private static Object sorted(Object value) {
		if (value instanceof Map<?, ?> map) {
			Map<String, Object> result = new TreeMap<>();
			((Map<String, Object>) map).forEach((k, v) -> result.put(k, sorted(v)));
			return result;
		}
		if (value instanceof List<?> list) {
			return list.stream().map(AuditTrail::sorted).toList();
		}
		return value;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> map(String value) {
		return value == null ? null : json.readValue(value, Map.class);
	}

	record Record(UUID eventId, Instant occurredAt, UUID actorId, String action, String targetType, UUID targetId,
			String targetKey, Map<String, Object> before, Map<String, Object> after, String correlationId) {
	}

	private record Stored(long sequence, Record record, String prevHash, String hash) {
	}

	/**
	 * {@code firstInconsistent}: o primeiro registro que não confere, ou nulo quando a cadeia está íntegra.
	 * {@code firstAnchorMismatch}: a primeira âncora cujo hash não é o da trilha (#8), ou nulo.
	 */
	record Verification(boolean valid, int checked, Long firstInconsistent, int anchorsChecked, Long firstAnchorMismatch) {
	}

	record Anchor(long sequence, String hash, Instant anchoredAt) {
	}

	/** Trecho exportado; {@code firstSequence} e {@code lastSequence} nulos quando o período não tem registros. */
	record Segment(Long firstSequence, Long lastSequence, List<Exported> items, List<Anchor> anchors,
			SegmentCheck verification) {
	}

	/** Verificação do trecho: elos com o registro anterior ao trecho e hashes recalculados. */
	record SegmentCheck(boolean valid, int checked, Long firstInconsistent) {
	}

	/** Registro como gravado, com os campos que entram no hash, para conferir fora do sistema. */
	record Exported(long sequence, UUID eventId, Instant occurredAt, UUID actorId, String action, String targetType,
			UUID targetId, String targetKey, Map<String, Object> before, Map<String, Object> after, String correlationId,
			String prevHash, String hash) {
	}

	static final class SegmentTooLarge extends RuntimeException {
		final long size;

		SegmentTooLarge(long size) {
			super("trecho com " + size + " registros");
			this.size = size;
		}
	}
}
