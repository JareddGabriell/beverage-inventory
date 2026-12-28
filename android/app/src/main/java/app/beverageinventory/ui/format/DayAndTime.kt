package app.beverageinventory.ui.format

import java.time.Clock
import java.time.format.DateTimeFormatter

/** Day and time on the phone's [clock]. A pattern of numbers only: the words stay in strings.xml. */
fun dayAndTime(clock: Clock): DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(clock.zone)
