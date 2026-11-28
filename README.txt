PHAW AI v0.1 — Android PWA Prototype

ပါဝင်သောအရာများ
- Dark + Purple UI
- Local Chat log (AI API မချိတ်ဆက်ရသေး)
- Personal Memory (localStorage)
- Tasks
- Approval request demo (အပြင်ဘက်ကို action မလုပ်ပါ)
- JSON export / local data reset
- Service Worker offline cache

Android မှာ စမ်းသပ်နည်း
1. ZIP ကို ဖြည်ပါ။
2. ဖိုင်များကို HTTPS static hosting ပေါ်တင်ပါ (ဥပမာ GitHub Pages သို့မဟုတ် အခြား static host)။
3. Android Chrome မှာ HTTPS URL ကိုဖွင့်ပါ။
4. Chrome menu > Add to Home screen / Install app ကိုရွေးပါ။
5. တစ်ကြိမ် online ဖွင့်ပြီး cache ရသွားလျှင် အခြေခံ UI ကို offline သုံးနိုင်သည်။

သတိပြုရန်
- index.html ကို file:// ဖြင့်ဖွင့်ရုံဖြင့် PWA install/offline service worker မရပါ။ HTTPS သို့မဟုတ် localhost လိုအပ်သည်။
- ဒေတာများကို browser localStorage ထဲမှာသာ သိမ်းသည်။ Browser data ဖျက်လျှင် ဒေတာပျောက်နိုင်သည်။ Export JSON ကို backup လုပ်ပါ။
- ဒီဗားရှင်းမှာ OpenAI API, voice, cloud sync, Gmail/Calendar, background agent မပါသေးပါ။
- API Key ကို frontend HTML/JS ထဲ တိုက်ရိုက်မထည့်ပါနှင့်။ AI API ချိတ်မည်ဆိုလျှင် server-side proxy နှင့် authentication ထည့်ပါ။
- Approval buttons များသည် demo အတွက်သာဖြစ်ပြီး အပြင်ဘက်အလုပ်ကို တကယ်မလုပ်ပါ။
