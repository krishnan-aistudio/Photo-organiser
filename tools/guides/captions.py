"""Captions and hashtags of the guide videos. Run in the edit.py WORK_DIR to print them with each timed script."""
T="#FrameSort #GalleryApp #AndroidApp "
C={
'01':("Set up FrameSort in under a minute: allow access, tap Scan, and let it sort your gallery. Your photos stay on your phone.",T+"#PhotoOrganizer #GetOrganised #AndroidTips #HowTo"),
'02':("Sort, swipe and save your favourites. A quick tour of the Photos tab in FrameSort.",T+"#PhotoGallery #AndroidTips #HowTo #PhotoManagement"),
'03':("Bills, tickets, recipes and notes, each in their own place. See how Smart Categories works, and how to correct a picture.",T+"#PhotoOrganizer #SmartGallery #GetOrganised #HowTo"),
'04':("Your own topic, your own keywords. Make a category in FrameSort and let it fill itself.",T+"#PhotoOrganizer #GetOrganised #AndroidTips #HowTo"),
'05':("Can't find that receipt? Type a word that is in the photo, and FrameSort finds it.",T+"#PhotoSearch #AndroidTips #Productivity #HowTo"),
'06':("Copy the text out of a bill, a ticket or a screenshot. It is read right on your phone.",T+"#TextFromPhoto #OCR #Productivity #HowTo"),
'07':("Put your best pictures together in one album without moving a single file.",T+"#PhotoAlbum #PhotoOrganizer #AndroidTips #HowTo"),
'08':("Tell FrameSort how you want your photos grouped, in your own words, and save the result as an album.",T+"#PhotoOrganizer #GetOrganised #Productivity #HowTo"),
'09':("The same photo saved twice? Find the copies, keep the best one, and get the space back.",T+"#DuplicatePhotos #PhoneStorage #CleanUp #HowTo"),
'10':("Three shots of the same moment? Compare them one by one and keep the best one.",T+"#SimilarPhotos #PhoneStorage #CleanUp #HowTo"),
'11':("Blurry shots, huge files and old screenshots, all in one place. Check them, then clear them.",T+"#PhoneStorage #CleanUp #Screenshots #HowTo"),
'12':("Deleted the wrong photo? The Recycle bin keeps it for about thirty days. Here is how to bring it back.",T+"#RecycleBin #RestorePhotos #AndroidTips #HowTo"),
'13':("Some photos are not for everyone. Lock them in FrameSort with a pattern, a password or your fingerprint.",T+"#Privacy #PhotoLock #AndroidTips #HowTo"),
'14':("Videos fill a phone faster than anything else. Watch them, sort them and clear the big ones.",T+"#VideoCleanup #PhoneStorage #CleanUp #HowTo"),
'15':("Phone almost full? See what is using your storage, and where to start clearing.",T+"#PhoneStorage #StorageFull #CleanUp #HowTo"),
'16':("Food, nature, places of worship and more, sorted by what is in the picture. Turn on Better photo sorting.",T+"#PhotoOrganizer #SmartGallery #AndroidTips #HowTo"),
'17':("Folders, daily scans, theme and Recycle bin. Four quick settings that make FrameSort work your way.",T+"#AndroidTips #AppSettings #GetOrganised #HowTo"),
}
if __name__=='__main__':
    import json,glob,sys
    for n,(c,h) in sorted(C.items()):
        if sys.argv[1:] and n not in sys.argv[1:]: continue
        j=json.load(open(glob.glob(f'out/framesort-{n}-*.json')[0]))
        t=lambda s:f"{int(s)//60}:{int(s)%60:02d}"
        print(f"## {int(n)}. {j['name']}\n\n{c}\n\n{h}\n\n| Time | Voiceover |\n| --- | --- |")
        for s,l in j['scenes']: print(f"| {t(s)} | {l} |")
        print()
