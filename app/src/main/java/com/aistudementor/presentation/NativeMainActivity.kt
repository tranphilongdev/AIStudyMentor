package com.aistudementor.presentation

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.aistudementor.R
import com.aistudementor.databinding.ActivityMentorBinding
import com.aistudementor.mentor.MentorViewModel
import com.aistudementor.mentor.AppLanguage
import com.aistudementor.mentor.ui.showLanguagePicker
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class MainActivity:AppCompatActivity() {
    private val vm:MentorViewModel by viewModels()
    override fun onCreate(savedInstanceState:Bundle?){
        if(android.os.Build.VERSION.SDK_INT<33)AppLanguage.initialize(this)
        super.onCreate(savedInstanceState)
        if(android.os.Build.VERSION.SDK_INT>=33)AppLanguage.initialize(this)
        val b=ActivityMentorBinding.inflate(layoutInflater);setContentView(b.root)
        b.toolbar.inflateMenu(R.menu.mentor_toolbar)
        b.toolbar.setOnMenuItemClickListener{item->
            if(item.itemId==R.id.actionLanguage){showLanguagePicker(this);true}else false
        }
        val nav=(supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController
        b.bottomNav.setupWithNavController(nav)
        val roots=setOf(R.id.mentorHome,R.id.mentorLibrary,R.id.mentorPractice,R.id.mentorProfile)
        nav.addOnDestinationChangedListener{_,destination,_->
            b.toolbar.title=destination.label
            b.bottomNav.isVisible=destination.id in roots
            val back=destination.id !in roots&&destination.id!=R.id.mentorAuth&&destination.id!=R.id.mentorOnboarding
            if(back)b.toolbar.setNavigationIcon(R.drawable.mentor_ic_back)else b.toolbar.navigationIcon=null
            b.toolbar.setNavigationOnClickListener{nav.navigateUp()}
        }
        lifecycleScope.launch{repeatOnLifecycle(Lifecycle.State.STARTED){vm.state.collect{s->
            b.loading.isVisible=s.busy
            val current=nav.currentDestination?.id
            val target=when{ s.uid==null->R.id.mentorAuth;s.profile==null->null;!s.profile.onboardingCompleted->R.id.mentorOnboarding;current in setOf(R.id.mentorAuth,R.id.mentorOnboarding)->R.id.mentorHome;else->null }
            if(target!=null&&current!=target)nav.navigate(target,null,NavOptions.Builder().setPopUpTo(R.id.mentor_graph,true).build())
            (s.error?:s.notice)?.let{message->Snackbar.make(b.root,message,Snackbar.LENGTH_LONG).setAction(getString(R.string.text_close)){ }.show();vm.consumeMessage()}
        }}}
    }
}
