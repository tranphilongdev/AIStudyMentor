package com.aistudementor.mentor.ui

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.aistudementor.R
import com.aistudementor.databinding.FragmentMentorAuthBinding
import com.aistudementor.databinding.FragmentMentorOnboardingBinding
import com.aistudementor.mentor.*

class AuthFragment:Fragment(R.layout.fragment_mentor_auth){
    private val vm:MentorViewModel by activityViewModels()
    private var register=false
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);register=savedInstanceState?.getBoolean("register")?:false}
    override fun onSaveInstanceState(outState:Bundle){outState.putBoolean("register",register);super.onSaveInstanceState(outState)}
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){val b=FragmentMentorAuthBinding.bind(view)
        bindLanguageButton(b.language)
        b.email.inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        fun render(){b.confirmLayout.isVisible=register;b.submit.text=if(register)getString(R.string.text_create_account) else getString(R.string.text_sign_in);b.switchMode.text=if(register)getString(R.string.text_already_have_an_account_sign_in) else getString(R.string.text_do_not_have_an_account_sign_up);b.passwordLayout.helperText=if(register)getString(R.string.text_at_least_8_characters_with_uppercase_and_lowercase_letters_a_num) else null}
        render();b.switchMode.setOnClickListener{register=!register;render()}
        b.submit.setOnClickListener{vm.auth(b.email.text.toString(),b.password.text.toString(),b.confirm.text.toString(),register)}
        b.reset.setOnClickListener{vm.reset(b.email.text.toString())}
        observe(vm){b.submit.isEnabled=!it.busy;b.switchMode.isEnabled=!it.busy;b.reset.isEnabled=!it.busy}
    }
}
class OnboardingFragment:Fragment(R.layout.fragment_mentor_onboarding){
    private val vm:MentorViewModel by activityViewModels()
    private var level="HIGH_SCHOOL";private var style="STEP_BY_STEP";private val selected=mutableSetOf<String>()
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){val b=FragmentMentorOnboardingBinding.bind(view);val p=vm.state.value.profile
        level=savedInstanceState?.getString("level")?:p?.educationLevel?:level;style=savedInstanceState?.getString("style")?:p?.explanationStyle?:style
        selected.clear();selected.addAll(savedInstanceState?.getStringArrayList("subjects")?:p?.subjects?:emptyList());b.name.setText(p?.displayName)
        chips(b.levels,levelNames,setOf(level)){key,checked->if(checked)level=key}
        chips(b.subjects,subjectNames,selected,false){key,checked->if(checked)selected.add(key)else selected.remove(key)}
        chips(b.styles,styleNames,setOf(style)){key,checked->if(checked)style=key}
        b.save.setOnClickListener{vm.saveProfile(b.name.text.toString(),level,style,selected.toList())};b.switchAccount.setOnClickListener{vm.logout()};observe(vm){b.save.isEnabled=!it.busy}
    }
    override fun onSaveInstanceState(out:Bundle){out.putString("level",level);out.putString("style",style);out.putStringArrayList("subjects",ArrayList(selected));super.onSaveInstanceState(out)}
}
