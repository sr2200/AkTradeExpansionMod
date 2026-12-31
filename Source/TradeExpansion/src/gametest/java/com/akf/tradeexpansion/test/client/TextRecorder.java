package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.test.mixin.client.GuiTextRenderStateAccessor;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.ColoredRectangleRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;

import java.util.ArrayList;
import java.util.List;

/**
 * Records the texts of one rendered frame: what they say, the screen area they cover (after scaling and clipping) and
 * their color, so a test can find texts that overlap or leave the screen; and the frame's filled rectangles (meters,
 * graph lines). Fed by GuiRenderStateMixin on the render thread.
 */
public final class TextRecorder {
	private TextRecorder() {
	}

	/**
	 * One text of the frame; {@code stratum} grows for layers drawn on top (tooltips, overlays). {@code color}: the
	 * text's ARGB color (styled parts of a text may have their own). {@code afterMark}: drawn after the frame's mark
	 * ({@link #onMark}: the "sell all" box over the goods list). {@code styleColor}: RGB of the first styled
	 * color in the text (a tooltip line made with withColor), -1 when none.
	 */
	public record Text(String text, int x0, int y0, int x1, int y1, int stratum, int color, boolean afterMark, int styleColor) {
		public int width() {
			return x1 - x0;
		}

		public int height() {
			return y1 - y0;
		}

		/** The area of this text overlaps the rectangle. */
		public boolean inside(int rx0, int ry0, int rx1, int ry1) {
			return x1 > rx0 && x0 < rx1 && y1 > ry0 && y0 < ry1;
		}

		@Override
		public String toString() {
			return "\"" + text + "\"@" + x0 + "," + y0 + "-" + x1 + "," + y1;
		}
	}

	/**
	 * One filled rectangle of the frame (GuiGraphicsExtractor.fill), in screen GUI pixels after the pose and clipping.
	 * {@code color}: its ARGB color (the top color of a gradient).
	 */
	public record Fill(int x0, int y0, int x1, int y1, int stratum, int color) {
		public int width() {
			return x1 - x0;
		}

		public int height() {
			return y1 - y0;
		}

		@Override
		public String toString() {
			return String.format("#%08X@%d,%d-%d,%d", color, x0, y0, x1, y1);
		}
	}

	private enum State { IDLE, ARMED, RECORDING }

	private static volatile State state = State.IDLE;
	private static final List<Text> current = new ArrayList<>();
	private static volatile List<Text> captured;
	private static final List<Fill> currentFills = new ArrayList<>();
	private static volatile List<Fill> capturedFills = List.of();
	private static int stratum;
	private static int mark = -1;

	/** Start of a frame (GuiRenderState.reset). */
	public static void onFrame() {
		stratum = 0;
		switch (state) {
			case ARMED -> {
				current.clear();
				currentFills.clear();
				mark = -1;
				state = State.RECORDING;
			}
			case RECORDING -> {
				List<Text> frame = new ArrayList<>(current);
				if (mark >= 0) {
					for (int i = mark; i < frame.size(); i++) {
						Text t = frame.get(i);
						frame.set(i, new Text(t.text(), t.x0(), t.y0(), t.x1(), t.y1(), t.stratum(), t.color(), true, t.styleColor()));
					}
				}
				capturedFills = List.copyOf(currentFills);
				captured = List.copyOf(frame);
				state = State.IDLE;
			}
			default -> {
			}
		}
	}

	public static void onNextStratum() {
		stratum++;
	}

	/** Texts recorded from now on in this frame are {@code afterMark}. */
	public static void onMark() {
		if (state == State.RECORDING && mark < 0) mark = current.size();
	}

	public static void onText(GuiTextRenderState text) {
		if (state != State.RECORDING) return;
		ScreenRectangle bounds = text.bounds();
		if (bounds == null || bounds.width() <= 0 || bounds.height() <= 0) return; // clipped away
		StringBuilder sb = new StringBuilder();
		int[] styleColor = {-1};
		GuiTextRenderStateAccessor access = (GuiTextRenderStateAccessor) (Object) text;
		access.ak_trade_expansion_test$text().accept((index, style, codePoint) -> {
			sb.appendCodePoint(codePoint);
			if (styleColor[0] < 0 && style.getColor() != null) styleColor[0] = style.getColor().getValue() & 0xFFFFFF;
			return true;
		});
		String s = sb.toString();
		if (s.isBlank()) return;
		// 26.4.1: the bounds end at the last glyph's cell, up to 6 pixels right of what is drawn (")", "l"): no wider than the text.
		int right = bounds.right();
		if (text.pose.m00() > 0) {
			float width = net.minecraft.client.Minecraft.getInstance().font.width(access.ak_trade_expansion_test$text()) * text.pose.m00();
			right = Math.min(right, bounds.left() + (int) Math.ceil(width) + 1); // + 1: the shadow
		}
		current.add(new Text(s, bounds.left(), bounds.top(), right, bounds.bottom(), stratum, access.ak_trade_expansion_test$color(), false, styleColor[0]));
	}

	public static void onElement(Object element) {
		if (state != State.RECORDING || !(element instanceof ColoredRectangleRenderState rect)) return;
		ScreenRectangle bounds = rect.bounds();
		if (bounds == null || bounds.width() <= 0 || bounds.height() <= 0) return;
		currentFills.add(new Fill(bounds.left(), bounds.top(), bounds.right(), bounds.bottom(), stratum, rect.col1()));
	}

	/** The filled rectangles of the frame last returned by {@link #capture}. */
	public static List<Fill> fills() {
		return capturedFills;
	}

	/**
	 * The layer of the screen itself: the one with the most texts (a screen may draw a blurred background first, so it
	 * is not always 0). Tooltips are drawn in the layers above it.
	 */
	public static int baseStratum(List<Text> texts) {
		java.util.Map<Integer, Long> counts = new java.util.HashMap<>();
		for (Text t : texts) counts.merge(t.stratum(), 1L, Long::sum);
		return counts.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(0);
	}

	/** The texts of the next whole frame. */
	public static List<Text> capture(ClientGameTestContext context) {
		captured = null;
		state = State.ARMED;
		context.waitFor(client -> captured != null, 200);
		return captured;
	}
}
