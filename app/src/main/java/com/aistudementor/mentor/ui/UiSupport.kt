package com.aistudementor.mentor.ui

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aistudementor.R
import com.aistudementor.mentor.MentorState
import com.aistudementor.mentor.MentorViewModel
import com.aistudementor.mentor.AppLanguage
import com.aistudementor.mentor.localizedSubjects
import com.aistudementor.mentor.localizedLevels
import com.aistudementor.mentor.localizedStyles
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch

val Fragment.subjectNames get()=localizedSubjects(requireContext())
val Fragment.levelNames get()=localizedLevels(requireContext())
val Fragment.styleNames get()=localizedStyles(requireContext())

fun Fragment.bindLanguageButton(button:android.widget.TextView){
    val names=arrayOf(getString(R.string.language_english),getString(R.string.language_vietnamese))
    val current=AppLanguage.supported.indexOf(AppLanguage.current(requireContext())).coerceAtLeast(0)
    button.text=getString(R.string.language_selected,names[current])
    button.setOnClickListener{showLanguagePicker(requireContext())}
}

fun Fragment.observe(vm:MentorViewModel,render:(MentorState)->Unit){viewLifecycleOwner.lifecycleScope.launch{viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED){vm.state.collect{render(it)}}}}
fun Fragment.chips(group:ChipGroup,values:Map<String,String>,selected:Set<String>,single:Boolean=true,onChange:(String,Boolean)->Unit){
    group.isSingleSelection=single;group.removeAllViews()
    values.forEach{(key,label)->val chip=Chip(requireContext()).apply{id=View.generateViewId();tag=key;text=label;isCheckable=true;isChecked=key in selected;ensureAccessibleTouchTarget(48.dp);setOnCheckedChangeListener{_,checked->onChange(key,checked)}};group.addView(chip)}
}
val Int.dp get()=(this*android.content.res.Resources.getSystem().displayMetrics.density).toInt()
fun LinearLayout.label(value:String,heading:Boolean=false){addView(TextView(context).apply{text=value;textSize=if(heading)20f else 16f;setTextColor(context.getColor(R.color.mentor_ink));setPadding(0,if(heading)20.dp else 4.dp,0,12.dp);if(heading)setTypeface(typeface,android.graphics.Typeface.BOLD)})}
fun LinearLayout.action(title:String,subtitle:String="",onClick:()->Unit){addView(MaterialButton(context,null,com.google.android.material.R.attr.materialButtonOutlinedStyle).apply{text=if(subtitle.isBlank())title else "$title\n$subtitle";isAllCaps=false;textSize=16f;gravity=android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL;minHeight=72.dp;maxLines=4;cornerRadius=16.dp;layoutParams=LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=10.dp};setPadding(16.dp,12.dp,16.dp,12.dp);setOnClickListener{onClick()}})}
fun LinearLayout.empty(title:String,description:String){label(title,true);label(description)}
