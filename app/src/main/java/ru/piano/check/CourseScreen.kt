package ru.piano.check

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun CourseScreen(state:LessonState, session:LessonSession, songs:Boolean, melodyGrid:LazyGridState, close:()->Unit, open:(Int)->Unit) {
    val items = if (songs) melodies else course
    val completed = items.count { session.passed(it.id) }
    val sections = if (songs) melodySections else
        listOf("Первые ноты","Пульс и ритм","Игра двумя руками","Фразировка и итоговая пьеса")
            .zip(course.chunked(5)).toMap()
    val currentId = if (songs) state.plan.lesson else session.currentLesson
    val grid = if (songs) melodyGrid else rememberLazyGridState(initialFirstVisibleItemIndex=(currentId-1)/5*6)
    Column(Modifier.fillMaxSize().duckBackground(DuckPattern.HOME).padding(horizontal=22.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=close) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад",tint=Ink) }
            Text(if (songs) "Мелодии" else "Уроки",fontSize=23.sp,color=Ink,fontWeight=FontWeight.Bold,
                modifier=Modifier.padding(end=12.dp))
            Spacer(Modifier.weight(1f))
            Column(Modifier.width(152.dp), horizontalAlignment=Alignment.End) {
                Text("Пройдено $completed\u00a0из\u00a0${items.size}",color=Accent,fontWeight=FontWeight.SemiBold,
                    fontSize=15.sp,textAlign=TextAlign.End,modifier=Modifier.padding(bottom=4.dp))
                LinearProgressIndicator(progress={completed.toFloat()/items.size},modifier=Modifier.fillMaxWidth(),
                    color=Beret,trackColor=LilacStrong)
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(276.dp),state=grid,contentPadding=PaddingValues(bottom=24.dp),
            horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            sections.forEach { (heading,group) ->
                item(span={GridItemSpan(maxLineSpan)}) {
                    Text(heading,color=Ink,fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=14.dp))
                }
                items(group,key={it.id}) { item ->
                    val current=item.id==currentId
                    val passed=session.passed(item.id)
                    Row(Modifier.fillMaxWidth().heightIn(min=if(songs) 76.dp else 86.dp).background(if(current) LilacStrong else Color.White,
                        RoundedCornerShape(18.dp)).clickable { open(item.id) }.padding(14.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        val firstLine = if (songs) Modifier.alignByBaseline() else Modifier
                        if (songs) {
                            Column(firstLine.widthIn(min=16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                Text("♫",color=Accent,fontSize=21.sp,fontWeight=FontWeight.Bold)
                                if (passed) Icon(Icons.Default.Check,"Пройдено",Modifier.padding(top=4.dp).size(16.dp),tint=Accent)
                            }
                        } else Text(item.number,color=Accent,fontSize=21.sp,fontWeight=FontWeight.Bold)
                        Spacer(Modifier.width(if(songs) 10.dp else 14.dp))
                        Column(Modifier.weight(1f).then(firstLine)) {
                            val maxLines = if (songs) 1 else Int.MAX_VALUE
                            Text(item.title,fontWeight=FontWeight.SemiBold,fontSize=17.sp,color=Ink,
                                maxLines=maxLines,overflow=TextOverflow.Ellipsis)
                            val subtitle = when {
                                item.melody != null -> item.melody.credit
                                item.id==state.plan.lesson && state.paused -> "Продолжить · такт ${state.bar}"
                                else -> {
                                    val hand=if(item.hand==Hand.BOTH) "Обе руки" else item.hand.label+" рука"
                                    "$hand  ·  ${item.meter}/4" + if(item.id<5) "" else "  ·  ♩ ${item.target}"
                                }
                            }
                            Text(subtitle,color=Muted,fontSize=14.sp,maxLines=maxLines,overflow=TextOverflow.Ellipsis,
                                letterSpacing=if (songs) 0.sp else TextUnit.Unspecified)
                        }
                        if(!songs && passed) Icon(Icons.Default.Check,"Пройдено",tint=Accent)
                    }
                }
            }
        }
    }
}
