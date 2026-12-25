package com.folenzo.app.engine.slides

/*
 * What a slide looks like, ready to draw: every size is in points and every colour is settled (0xAARRGGBB). Nothing here
 * knows about Android; the app draws it.
 */

class Slide(val background: Fill?, val shapes: List<Shape>) {
    /** Everything written on it, for a screen reader. */
    val words: String by lazy {
        shapes.flatMap { s -> listOfNotNull(s.text) + s.table?.rows.orEmpty().flatMap { r -> r.cells.mapNotNull { it.text } } }
            .flatMap { it.paras }.map { p -> p.runs.joinToString("") { it.text }.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }
    /** The picture files it needs. */
    val pictures: Set<String> by lazy {
        (listOf(background) + shapes.flatMap { s -> listOf(s.fill) + s.table?.rows.orEmpty().flatMap { r -> r.cells.map { it.fill } } }).mapNotNullTo(HashSet()) { (it as? Fill.Picture)?.part }
    }
}

class Edges(val l: Float, val t: Float, val r: Float, val b: Float)

sealed interface Fill {
    class Solid(val color: Int) : Fill
    /** [angle] in degrees, clockwise from left to right; [round] runs from the middle out. */
    class Gradient(val stops: List<Pair<Float, Int>>, val angle: Float, val round: Boolean) : Fill
    /** [crop] and [inset] are parts of the whole, from each side. */
    class Picture(val part: String, val crop: Edges, val inset: Edges, val alpha: Float, val tile: Boolean, /** Its dark and light parts in two colours. */ val tones: Pair<Int, Int>? = null) : Fill
}

class Line(val width: Float, val fill: Fill, val dash: List<Float>, val round: Boolean, val head: String?, val tail: String?)
class Shadow(val color: Int, val blur: Float, val dx: Float, val dy: Float)

/** M, L, C and Z with their points, in the shape's own box. */
class Outline(val ops: String, val points: FloatArray, val filled: Boolean = true, val stroked: Boolean = true, /** Below 0 darker, above 0 lighter. */ val shade: Float = 0f)

/** One thing on a slide. [turn] is in degrees around its middle; flips turn over the outline, never the words. */
class Shape(
    val x: Float, val y: Float, val w: Float, val h: Float, val turn: Float = 0f, val flipH: Boolean = false, val flipV: Boolean = false,
    val outlines: List<Outline> = emptyList(), val fill: Fill? = null, val line: Line? = null, val shadow: Shadow? = null,
    val text: TextBox? = null, /** Where the words go in the shape. */ val textAt: Edges = Edges(0f, 0f, w, h), val table: Table? = null,
)

enum class Align { START, CENTER, END, JUSTIFY }
enum class Anchor { TOP, MIDDLE, BOTTOM }

/** [shrink]: words that don't fit are made smaller, as PowerPoint does. [turn] is 0, 90 or 270. */
class TextBox(val paras: List<Para>, val inset: Edges, val anchor: Anchor, val wrap: Boolean, val shrink: Boolean, val turn: Int, val centered: Boolean = false, val columns: Int = 1, val between: Float = 0f)

class Run(
    val text: String, val size: Float, val color: Int, val font: String, val bold: Boolean = false, val italic: Boolean = false,
    val underline: Boolean = false, val strike: Boolean = false, val raise: Float = 0f, val spacing: Float = 0f,
)

/** Space is in points, or a part of the line's height. */
class Space(val points: Float?, val part: Float?)
class Bullet(val text: String, val color: Int, val size: Float, val font: String)
class Para(
    val runs: List<Run>, val align: Align, val left: Float, val indent: Float, val before: Space, val after: Space, val line: Space,
    val bullet: Bullet?, /** The size of an empty line. */ val size: Float, val rtl: Boolean,
)

class Table(val columns: List<Float>, val rows: List<Row>) {
    class Row(val height: Float, val cells: List<Cell>)
    /** [wide] and [high] count the columns and rows it covers; a covered cell is [hidden]. */
    class Cell(val text: TextBox?, val fill: Fill?, val left: Line?, val top: Line?, val right: Line?, val bottom: Line?, val wide: Int, val high: Int, val hidden: Boolean)
}
