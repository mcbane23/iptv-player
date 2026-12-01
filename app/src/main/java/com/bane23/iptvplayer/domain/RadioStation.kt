package com.bane23.iptvplayer.domain

/** Radio stanica iz liste: kanal i naziv njegove kategorije (za čipove i opis ispod naziva). */
data class RadioStation(val channel: Channel, val category: String?)
