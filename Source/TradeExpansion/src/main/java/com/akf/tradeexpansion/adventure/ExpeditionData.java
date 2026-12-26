package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * AB-22 (v1.71): what was found in the present resource worlds of AK Spare Earth, the maps handed out there, and the finds
 * not told at a market yet. A resource world made anew has the same dimension, so its generation tells them apart: what
 * was noted of an earlier one is forgotten at the first look at the next.
 */
public final class ExpeditionData extends SavedData {
	/** No camp was made yet. */
	public static final long NO_CAMP = -1;
	/** Finds waiting to be told at most (a player may never come back). */
	private static final int MAX_NEWS = 64;

	/** A find first made by {@code player}, not on the boards yet. */
	public record News(UUID player, Identifier structure, long generation) {
		static final Codec<News> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("player").forGetter(News::player),
				Identifier.CODEC.fieldOf("structure").forGetter(News::structure),
				Codec.LONG.fieldOf("generation").forGetter(News::generation)
		).apply(i, News::new));
	}

	private record Found(Identifier structure, List<UUID> players) {
		static final Codec<Found> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("structure").forGetter(Found::structure),
				UUIDUtil.CODEC.listOf().fieldOf("players").forGetter(Found::players)
		).apply(i, Found::new));
	}

	/** One resource world as saved. */
	private record Saved(String dimension, long generation, List<Found> found, List<String> maps, boolean theme, long camp) {
		static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("dimension").forGetter(Saved::dimension),
				Codec.LONG.fieldOf("generation").forGetter(Saved::generation),
				Found.CODEC.listOf().optionalFieldOf("found", List.of()).forGetter(Saved::found),
				Codec.STRING.listOf().optionalFieldOf("maps", List.of()).forGetter(Saved::maps),
				Codec.BOOL.optionalFieldOf("theme", false).forGetter(Saved::theme),
				Codec.LONG.optionalFieldOf("camp", NO_CAMP).forGetter(Saved::camp)
		).apply(i, Saved::new));
	}

	private static final class Notes {
		final long generation;
		final Map<Identifier, Set<UUID>> found = new LinkedHashMap<>();
		final Set<String> maps = new LinkedHashSet<>();
		boolean theme;
		long camp = NO_CAMP;
		/** Server tick the next place for the camp may be looked for (not saved). */
		int nextLook;

		Notes(long generation) {
			this.generation = generation;
		}
	}

	public static final Codec<ExpeditionData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Saved.CODEC.listOf().optionalFieldOf("worlds", List.of()).forGetter(ExpeditionData::save),
			News.CODEC.listOf().optionalFieldOf("news", List.of()).forGetter(d -> List.copyOf(d.news))
	).apply(i, ExpeditionData::new));

	public static final SavedDataType<ExpeditionData> TYPE = new SavedDataType<>(TradeExpansion.id("expeditions"), ExpeditionData::new, CODEC, null);

	private final Map<String, Notes> worlds = new TreeMap<>();
	private final List<News> news = new ArrayList<>();

	public ExpeditionData() {
	}

	private ExpeditionData(List<Saved> saved, List<News> news) {
		for (Saved s : saved) {
			Notes notes = new Notes(s.generation());
			for (Found f : s.found()) notes.found.put(f.structure(), new LinkedHashSet<>(f.players()));
			notes.maps.addAll(s.maps());
			notes.theme = s.theme();
			notes.camp = s.camp();
			worlds.put(s.dimension(), notes);
		}
		this.news.addAll(news);
	}

	private List<Saved> save() {
		List<Saved> out = new ArrayList<>();
		worlds.forEach((dimension, n) -> out.add(new Saved(dimension, n.generation,
				n.found.entrySet().stream().map(e -> new Found(e.getKey(), List.copyOf(e.getValue()))).toList(), List.copyOf(n.maps), n.theme, n.camp)));
		return out;
	}

	public static ExpeditionData get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	private Notes notes(String dimension, long generation) {
		Notes notes = worlds.get(dimension);
		if (notes == null || notes.generation != generation) {
			notes = new Notes(generation);
			worlds.put(dimension, notes);
		}
		return notes;
	}

	/** Whether {@code player} already found a {@code structure} in this generation. */
	public boolean found(String dimension, long generation, Identifier structure, UUID player) {
		return notes(dimension, generation).found.getOrDefault(structure, Set.of()).contains(player);
	}

	/** Notes the find; returns whether nobody had found a {@code structure} in this generation before. */
	public boolean addFound(String dimension, long generation, Identifier structure, UUID player) {
		Set<UUID> players = notes(dimension, generation).found.computeIfAbsent(structure, s -> new LinkedHashSet<>());
		boolean first = players.isEmpty();
		if (players.add(player)) setDirty();
		return first;
	}

	/** Notes that a map (or the news that there is none) was given for {@code key}; false when it was before. */
	public boolean addMap(String dimension, long generation, String key) {
		boolean added = notes(dimension, generation).maps.add(key);
		if (added) setDirty();
		return added;
	}

	/** Whether {@link #addMap} was called for {@code key}. */
	public boolean hasMap(String dimension, long generation, String key) {
		return notes(dimension, generation).maps.contains(key);
	}

	/** AB-23 (v1.72): notes that the theme of this generation was looked at; false when it was before. */
	public boolean addTheme(String dimension, long generation) {
		Notes notes = notes(dimension, generation);
		if (notes.theme) return false;
		notes.theme = true;
		setDirty();
		return true;
	}

	/** AB-24 (v1.74): the market of this generation's camp, or {@link #NO_CAMP}. */
	public long camp(String dimension, long generation) {
		return notes(dimension, generation).camp;
	}

	public void setCamp(String dimension, long generation, long market) {
		notes(dimension, generation).camp = market;
		setDirty();
	}

	/** Whether a place for the camp may be looked for at server tick {@code now}; then not again for {@code pause} ticks. */
	boolean lookForCamp(String dimension, long generation, int now, int pause) {
		Notes notes = notes(dimension, generation);
		if (now < notes.nextLook) return false;
		notes.nextLook = now + pause;
		return true;
	}

	public void addNews(News find) {
		news.add(find);
		while (news.size() > MAX_NEWS) news.removeFirst();
		setDirty();
	}

	/** Whether {@code player} has finds to tell. */
	public boolean hasNews(UUID player) {
		return news.stream().anyMatch(n -> n.player().equals(player));
	}

	/** Takes out the finds {@code player} has to tell. */
	public List<News> takeNews(UUID player) {
		List<News> mine = news.stream().filter(n -> n.player().equals(player)).toList();
		if (news.removeAll(mine)) setDirty();
		return mine;
	}

	/** Forgets everything (the in-game tests). */
	public void clear() {
		worlds.clear();
		news.clear();
		setDirty();
	}
}
