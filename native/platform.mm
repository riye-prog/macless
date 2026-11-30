#include "platform.hpp"
#include "core.hpp"
#include <AppKit/AppKit.h>
#include <UniformTypeIdentifiers/UniformTypeIdentifiers.h>
#include <WebKit/WebKit.h>
#include <ScreenCaptureKit/ScreenCaptureKit.h>
#include <CoreVideo/CoreVideo.h>
#include <CoreMedia/CoreMedia.h>
#include <CoreGraphics/CoreGraphics.h>
#include <algorithm>
#include <cmath>
#include <memory>
#include <limits>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unistd.h>

namespace {
struct SourceState{
    std::mutex mutex;
    std::shared_ptr<const std::vector<uint8_t>> pixels;
    int width=0,height=0,sequence=0;
    bool stopped=false;
    std::string error;
};
std::mutex sourceMutex;
std::unordered_map<int,std::shared_ptr<SourceState>> sourceStates;
std::vector<toolscreen::WindowSource> sourceWindows;
std::string windowStatus;
NSMutableDictionary<NSNumber*,SCWindow*>* windowObjects;

std::shared_ptr<SourceState> findSource(int id){std::lock_guard lock(sourceMutex);auto found=sourceStates.find(id);return found==sourceStates.end()?nullptr:found->second;}
bool sourceStopped(const std::shared_ptr<SourceState>& state){std::lock_guard lock(state->mutex);return state->stopped;}
void setSourceError(const std::shared_ptr<SourceState>& state,NSError* error){if(!state)return;std::lock_guard lock(state->mutex);state->error=error?error.localizedDescription.UTF8String:"Source unavailable";}
void sizeWindowCapture(SCStreamConfiguration* config,CGSize points,double backingScale,double maxWidth){
    double scale=std::min({backingScale,maxWidth/std::max(points.width,1.),1920./std::max(points.height,1.)});
    config.width=std::max(1,int(std::round(points.width*scale)));
    config.height=std::max(1,int(std::round(points.height*scale)));
}
void storePixels(const std::shared_ptr<SourceState>& state,std::vector<uint8_t> pixels,int width,int height){
    if(width<1||height<1||int64_t(width)*height>16777216||pixels.size()!=size_t(width)*height*4)return;
    std::shared_ptr<const std::vector<uint8_t>> previous;
    {
        std::lock_guard lock(state->mutex);
        if(state->stopped)return;
        if(state->error.empty()&&state->width==width&&state->height==height)previous=state->pixels;
    }
    if(previous&&*previous==pixels)return;
    auto next=std::make_shared<const std::vector<uint8_t>>(std::move(pixels));
    std::lock_guard lock(state->mutex);
    if(state->stopped)return;
    state->error.clear();
    state->pixels=std::move(next);
    state->width=width;
    state->height=height;
    state->sequence=state->sequence==std::numeric_limits<int>::max()?1:state->sequence+1;
}

}

@interface TSNativeSource:NSObject<SCStreamOutput,SCStreamDelegate,WKNavigationDelegate>{
@public
    std::shared_ptr<SourceState> state;
    SCStream* stream;
    WKWebView* web;
    NSWindow* browserWindow;
    NSTimer* timer;
    BOOL snapshotPending;
    BOOL botWindow;
    CGSize botFrameSize;
    double botBackingScale;
    SCStreamConfiguration* botConfiguration;
}
-(void)startBrowser:(NSString*)url;
-(void)startWindow:(SCWindow*)window;
-(void)findBotWindow;
-(void)stop;
@end

@implementation TSNativeSource
-(void)startBrowser:(NSString*)url{
    WKWebViewConfiguration* config=[[WKWebViewConfiguration alloc] init];
    config.mediaTypesRequiringUserActionForPlayback=WKAudiovisualMediaTypeAll;
    web=[[WKWebView alloc] initWithFrame:NSMakeRect(0,0,960,540) configuration:config];
    web.navigationDelegate=self;web.underPageBackgroundColor=NSColor.clearColor;
    browserWindow=[[NSWindow alloc] initWithContentRect:NSMakeRect(-20000,-20000,960,540) styleMask:NSWindowStyleMaskBorderless backing:NSBackingStoreBuffered defer:NO];
    browserWindow.releasedWhenClosed=NO;browserWindow.contentView=web;browserWindow.opaque=NO;browserWindow.backgroundColor=NSColor.clearColor;
    NSURL* address=[NSURL URLWithString:url];
    if(address.isFileURL)[web loadFileURL:address allowingReadAccessToURL:address.URLByDeletingLastPathComponent];
    else if([address.scheme isEqualToString:@"https"]||[address.scheme isEqualToString:@"http"])[web loadRequest:[NSURLRequest requestWithURL:address]];
    else {std::lock_guard lock(state->mutex);state->error="Use an http, https or file URL";return;}
    __weak TSNativeSource* weakSelf=self;
    timer=[NSTimer scheduledTimerWithTimeInterval:1.0/15 repeats:YES block:^(NSTimer*){
        TSNativeSource* strongSelf=weakSelf;
        if(!strongSelf||strongSelf->snapshotPending||strongSelf->web.loading)return;
        strongSelf->snapshotPending=YES;
        WKSnapshotConfiguration* snapshot=[[WKSnapshotConfiguration alloc] init];snapshot.rect=strongSelf->web.bounds;snapshot.snapshotWidth=@960;
        [strongSelf->web takeSnapshotWithConfiguration:snapshot completionHandler:^(NSImage* image,NSError* error){
            strongSelf->snapshotPending=NO;
            if(error||!image){setSourceError(strongSelf->state,error);return;}
            CGImageRef cg=[image CGImageForProposedRect:nil context:nil hints:nil];
            if(!cg)return;
            int width=960,height=540;
            std::vector<uint8_t> pixels(size_t(width)*height*4);
            CGColorSpaceRef space=CGColorSpaceCreateDeviceRGB();
            CGContextRef drawing=CGBitmapContextCreate(pixels.data(),width,height,8,width*4,space,CGBitmapInfo(kCGImageAlphaPremultipliedLast)|CGBitmapInfo(kCGBitmapByteOrder32Big));
            CGColorSpaceRelease(space);
            if(!drawing)return;
            CGContextDrawImage(drawing,CGRectMake(0,0,width,height),cg);CGContextRelease(drawing);
            for(size_t i=0;i<pixels.size();i+=4){int alpha=pixels[i+3];if(alpha>0&&alpha<255)for(int c=0;c<3;++c)pixels[i+c]=uint8_t(std::min(255,int(pixels[i+c])*255/alpha));}
            storePixels(strongSelf->state,std::move(pixels),width,height);
        }];
    }];
    [[NSRunLoop mainRunLoop] addTimer:timer forMode:NSRunLoopCommonModes];
}
-(void)webView:(WKWebView*)view didFailNavigation:(WKNavigation*)navigation withError:(NSError*)error{(void)view;(void)navigation;setSourceError(state,error);}
-(void)webView:(WKWebView*)view didFailProvisionalNavigation:(WKNavigation*)navigation withError:(NSError*)error{(void)view;(void)navigation;setSourceError(state,error);}
-(void)retryBotWindow{
    __weak TSNativeSource* weakSelf=self;
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW,3*NSEC_PER_SEC),dispatch_get_main_queue(),^{
        TSNativeSource* source=weakSelf;
        if(source&&!sourceStopped(source->state)&&!source->stream)[source findBotWindow];
    });
}
-(void)findBotWindow{
    botWindow=YES;
    if(!CGPreflightScreenCaptureAccess()){
        {std::lock_guard lock(state->mutex);state->error="Allow Screen Recording for Minecraft or Java to mirror the bot.";}
        [self retryBotWindow];
        return;
    }
    [SCShareableContent getShareableContentExcludingDesktopWindows:YES onScreenWindowsOnly:NO completionHandler:^(SCShareableContent* content,NSError* error){
        if(sourceStopped(self->state))return;
        SCWindow* found=nil;
        for(SCWindow* window in content.windows){
            NSString* title=[window.title stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
            if(!title.length||[title caseInsensitiveCompare:@"Ninjabrain Bot"]!=NSOrderedSame||window.frame.size.width<1||window.frame.size.height<1)continue;
            if(!found||(window.isOnScreen&&!found.isOnScreen)||(window.isOnScreen==found.isOnScreen&&window.windowID>found.windowID))found=window;
        }
        dispatch_async(dispatch_get_main_queue(),^{
            if(sourceStopped(self->state))return;
            if(found){[self startWindow:found];return;}
            {std::lock_guard lock(self->state->mutex);self->state->error=error?error.localizedDescription.UTF8String:"Waiting for the Ninjabrain Bot window";}
            [self retryBotWindow];
        });
    }];
}
-(void)captureFailed:(SCStream*)capture error:(NSError*)error{
    dispatch_async(dispatch_get_main_queue(),^{
        if(capture!=self->stream||sourceStopped(self->state))return;
        if(self->botWindow&&!error){
            std::lock_guard lock(self->state->mutex);
            self->state->error="Waiting for the Ninjabrain Bot window";
        }else setSourceError(self->state,error);
        if(self->botWindow){
            NSError* removalError=nil;
            [capture removeStreamOutput:self type:SCStreamOutputTypeScreen error:&removalError];
            self->stream=nil;
            [self retryBotWindow];
        }
    });
}
-(void)watchBotWindow:(CGWindowID)windowId capture:(SCStream*)capture{
    __weak TSNativeSource* weakSelf=self;
    __weak SCStream* weakCapture=capture;
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW,2*NSEC_PER_SEC),dispatch_get_global_queue(QOS_CLASS_UTILITY,0),^{
        TSNativeSource* source=weakSelf;
        SCStream* watched=weakCapture;
        if(!source||!watched||sourceStopped(source->state))return;
        const void* identifier=reinterpret_cast<const void*>(uintptr_t(windowId));
        CFArrayRef ids=CFArrayCreate(nullptr,&identifier,1,nullptr);
        NSArray* windows=CFBridgingRelease(CGWindowListCreateDescriptionFromArray(ids));
        CFRelease(ids);
        BOOL exists=windows.count>0;
        CGRect bounds=CGRectZero;
        NSDictionary* description=windows.firstObject;
        NSDictionary* geometry=description[(__bridge NSString*)kCGWindowBounds];
        if(geometry)CGRectMakeWithDictionaryRepresentation((__bridge CFDictionaryRef)geometry,&bounds);
        dispatch_async(dispatch_get_main_queue(),^{
            if(source->stream!=watched||sourceStopped(source->state))return;
            if(!windows){[source watchBotWindow:windowId capture:watched];return;}
            if(exists){
                if(bounds.size.width>0&&bounds.size.height>0&&!CGSizeEqualToSize(bounds.size,source->botFrameSize)){
                    source->botFrameSize=bounds.size;
                    sizeWindowCapture(source->botConfiguration,bounds.size,source->botBackingScale,960.);
                    [watched updateConfiguration:source->botConfiguration completionHandler:^(NSError* failure){
                        if(failure)[source captureFailed:watched error:failure];
                    }];
                }
                [source watchBotWindow:windowId capture:watched];return;
            }
            [watched stopCaptureWithCompletionHandler:^(NSError*){}];
            [source captureFailed:watched error:nil];
        });
    });
}
-(void)startWindow:(SCWindow*)window{
    if(botWindow){
        std::lock_guard lock(state->mutex);
        state->error="Waiting for a frame. Open or restore the Ninjabrain Bot window.";
    }
    SCContentFilter* filter=[[SCContentFilter alloc] initWithDesktopIndependentWindow:window];
    SCStreamConfiguration* config=[[SCStreamConfiguration alloc] init];
    sizeWindowCapture(config,window.frame.size,filter.pointPixelScale,botWindow?960.:1920.);
    config.scalesToFit=YES;
    if(botWindow){botConfiguration=config;botFrameSize=window.frame.size;botBackingScale=filter.pointPixelScale;}
    config.pixelFormat=kCVPixelFormatType_32BGRA;config.minimumFrameInterval=CMTimeMake(1,30);config.queueDepth=3;config.showsCursor=NO;config.capturesAudio=NO;config.ignoreShadowsSingleWindow=YES;
    config.colorSpaceName=kCGColorSpaceSRGB;
    stream=[[SCStream alloc] initWithFilter:filter configuration:config delegate:self];
    NSError* error=nil;
    dispatch_queue_t queue=dispatch_queue_create("dev.riye.toolscreen.window-capture",DISPATCH_QUEUE_SERIAL);
    if(![stream addStreamOutput:self type:SCStreamOutputTypeScreen sampleHandlerQueue:queue error:&error]){[self captureFailed:stream error:error];return;}
    SCStream* started=stream;
    [started startCaptureWithCompletionHandler:^(NSError* failure){
        if(failure)[self captureFailed:started error:failure];
        else if(self->botWindow)[self watchBotWindow:window.windowID capture:started];
    }];
}
-(void)stream:(SCStream*)capture didStopWithError:(NSError*)error{[self captureFailed:capture error:error];}
-(void)stream:(SCStream*)capture didOutputSampleBuffer:(CMSampleBufferRef)sample ofType:(SCStreamOutputType)type{
    if(type!=SCStreamOutputTypeScreen||!CMSampleBufferIsValid(sample)||sourceStopped(state))return;
    CFArrayRef attachments=CMSampleBufferGetSampleAttachmentsArray(sample,false);
    if(attachments&&CFArrayGetCount(attachments)>0){
        NSDictionary* info=(__bridge NSDictionary*)CFArrayGetValueAtIndex(attachments,0);
        NSNumber* status=info[SCStreamFrameInfoStatus];
        if(status){
            auto frameStatus=SCFrameStatus(status.integerValue);
            if(botWindow&&(frameStatus==SCFrameStatusBlank||frameStatus==SCFrameStatusSuspended)){
                std::lock_guard lock(state->mutex);
                state->error="Window capture paused. Restore the Ninjabrain Bot window.";
            }
            if(frameStatus!=SCFrameStatusComplete&&frameStatus!=SCFrameStatusStarted)return;
        }
    }
    CVPixelBufferRef pixel=CMSampleBufferGetImageBuffer(sample);if(!pixel)return;
    int width=int(CVPixelBufferGetWidth(pixel)),height=int(CVPixelBufferGetHeight(pixel));size_t stride=CVPixelBufferGetBytesPerRow(pixel);
    if(width<1||height<1||int64_t(width)*height>16777216||CVPixelBufferLockBaseAddress(pixel,kCVPixelBufferLock_ReadOnly)!=kCVReturnSuccess)return;
    const uint8_t* input=static_cast<const uint8_t*>(CVPixelBufferGetBaseAddress(pixel));
    if(!input){CVPixelBufferUnlockBaseAddress(pixel,kCVPixelBufferLock_ReadOnly);return;}
    std::vector<uint8_t> output(size_t(width)*height*4);
    uint8_t visibleAlpha=0;
    for(int y=0;y<height;++y){
        const uint8_t* row=input+size_t(y)*stride;
        uint8_t* destination=output.data()+size_t(y)*width*4;
        for(int x=0;x<width;++x,row+=4,destination+=4){
            destination[0]=row[2];destination[1]=row[1];destination[2]=row[0];destination[3]=row[3];
            visibleAlpha|=row[3];
        }
    }
    CVPixelBufferUnlockBaseAddress(pixel,kCVPixelBufferLock_ReadOnly);
    if(botWindow&&!visibleAlpha){
        std::lock_guard lock(state->mutex);
        state->error="The bot window is transparent. Restore it or check its opacity.";
        return;
    }
    storePixels(state,std::move(output),width,height);
}
-(void)stop{
    {std::lock_guard lock(state->mutex);state->stopped=true;}
    [timer invalidate];timer=nil;
    [web stopLoading];web.navigationDelegate=nil;
    [browserWindow close];browserWindow=nil;web=nil;
    if(stream){NSError* error=nil;[stream removeStreamOutput:self type:SCStreamOutputTypeScreen error:&error];[stream stopCaptureWithCompletionHandler:^(NSError*){}];stream=nil;}
}
@end

namespace {
NSMutableDictionary<NSNumber*,TSNativeSource*>* runningSources(){static NSMutableDictionary<NSNumber*,TSNativeSource*>* instances;static dispatch_once_t once;dispatch_once(&once,^{instances=[NSMutableDictionary dictionary];});return instances;}
}

namespace toolscreen {
void initializePlatform(void*){}
void openImagePicker(bool background){
    dispatch_async(dispatch_get_main_queue(), ^{
        NSOpenPanel* panel=[NSOpenPanel openPanel];
        panel.allowedContentTypes=@[UTTypeImage];
        panel.canChooseDirectories=NO;
        panel.allowsMultipleSelection=NO;
        panel.message=@"Choose an image to overlay in Macscreen";
        [panel beginWithCompletionHandler:^(NSModalResponse response){
            if(response==NSModalResponseOK&&panel.URL.path){if(background)addBackground(panel.URL.path.UTF8String);else addImage(panel.URL.path.UTF8String);}
        }];
    });
}
const char* clipboardRead(ImGuiContext*){
    static thread_local std::string value;
    @autoreleasepool{
        NSString* text=[[NSPasteboard generalPasteboard] stringForType:NSPasteboardTypeString];
        value=text?text.UTF8String:"";
    }
    return value.c_str();
}
void clipboardWrite(ImGuiContext*,const char* text){
    @autoreleasepool{
        NSString* value=[NSString stringWithUTF8String:text?text:""];
        if(!value)return;
        NSPasteboard* clipboard=[NSPasteboard generalPasteboard];
        [clipboard clearContents];
        [clipboard setString:value forType:NSPasteboardTypeString];
    }
}
bool captureAccess(){return CGPreflightScreenCaptureAccess();}
void requestCaptureAccess(){dispatch_async(dispatch_get_main_queue(),^{CGRequestScreenCaptureAccess();});}
void refreshWindows(){
    if(!captureAccess()){std::lock_guard lock(sourceMutex);windowStatus="Enable Screen Recording for Minecraft or Java to capture windows.";return;}
    {std::lock_guard lock(sourceMutex);windowStatus="Refreshing windows...";}
    [SCShareableContent getShareableContentExcludingDesktopWindows:YES onScreenWindowsOnly:NO completionHandler:^(SCShareableContent* content,NSError* error){
        if(error){std::lock_guard lock(sourceMutex);windowStatus=error.localizedDescription.UTF8String;return;}
        dispatch_async(dispatch_get_main_queue(),^{
            windowObjects=[NSMutableDictionary dictionary];std::vector<WindowSource> windows;
            for(SCWindow* window in content.windows){if(window.frame.size.width<20||window.frame.size.height<20)continue;NSString* title=window.title;NSString* app=window.owningApplication.applicationName;if(!title.length)continue;windowObjects[@(window.windowID)]=window;windows.push_back({window.windowID,app?app.UTF8String:"Window",title.UTF8String});}
            std::lock_guard lock(sourceMutex);sourceWindows=std::move(windows);windowStatus=sourceWindows.empty()?"No capturable windows found":"";
        });
    }];
}
std::vector<WindowSource> windowSources(){std::lock_guard lock(sourceMutex);return sourceWindows;}
std::string captureStatus(){std::lock_guard lock(sourceMutex);return windowStatus;}
void startSource(int id,const std::string& path){
    auto state=std::make_shared<SourceState>();
    {std::lock_guard lock(sourceMutex);if(sourceStates.contains(id))return;sourceStates[id]=state;}
    NSString* source=[NSString stringWithUTF8String:path.c_str()];
    dispatch_async(dispatch_get_main_queue(),^{
        if(sourceStopped(state))return;
        TSNativeSource* capture=[[TSNativeSource alloc] init];capture->state=state;runningSources()[@(id)]=capture;
        if([source hasPrefix:@"browser:"])[capture startBrowser:[source substringFromIndex:8]];
        else if([source isEqualToString:@"window:ninjabrain"])[capture findBotWindow];
        else if([source hasPrefix:@"window:"]){
            NSArray<NSString*>* parts=[[source substringFromIndex:7] componentsSeparatedByString:@"|"];
            bool ownWindow=[parts[0] isEqualToString:@"self"];
            uint32_t windowId=uint32_t([parts[0] longLongValue]);SCWindow* window=windowObjects[@(windowId)];
            NSString* expectedApp=parts.count>=3?parts[1]:nil;NSString* expectedTitle=parts.count>=3?[[parts subarrayWithRange:NSMakeRange(2,parts.count-2)] componentsJoinedByString:@"|"]:nil;
            if(window&&expectedApp&&(![window.owningApplication.applicationName isEqualToString:expectedApp]||![window.title isEqualToString:expectedTitle]))window=nil;
            if(window)[capture startWindow:window];
            else [SCShareableContent getShareableContentExcludingDesktopWindows:YES onScreenWindowsOnly:NO completionHandler:^(SCShareableContent* content,NSError* error){
                if(error){setSourceError(state,error);return;}
                if(sourceStopped(state))return;
                SCWindow* found=nil;for(SCWindow* candidate in content.windows){bool idMatches=candidate.windowID==windowId;bool nameMatches=expectedApp&&[candidate.owningApplication.applicationName isEqualToString:expectedApp]&&[candidate.title isEqualToString:expectedTitle];if(ownWindow&&candidate.owningApplication.processID==getpid()&&candidate.title.length>0&&candidate.frame.size.width>300&&candidate.frame.size.height>200){if(!found||candidate.frame.size.width*candidate.frame.size.height>found.frame.size.width*found.frame.size.height)found=candidate;}else if((idMatches&&!expectedApp)||nameMatches){found=candidate;break;}}
                if(found)dispatch_async(dispatch_get_main_queue(),^{if(!sourceStopped(state))[capture startWindow:found];});else {std::lock_guard lock(state->mutex);state->error="The selected window is no longer available. Choose it again from Sources.";}
            }];
        }
    });
}
void stopSource(int id){
    auto source=findSource(id);if(source){std::lock_guard lock(source->mutex);source->stopped=true;}
    {std::lock_guard lock(sourceMutex);sourceStates.erase(id);}
    dispatch_async(dispatch_get_main_queue(),^{TSNativeSource* capture=runningSources()[@(id)];if(capture&&capture->state==source){[capture stop];[runningSources() removeObjectForKey:@(id)];}});
}
std::array<int,3> sourceInfo(int id){auto source=findSource(id);if(!source)return {0,0,0};std::lock_guard lock(source->mutex);return {source->width,source->height,source->sequence};}
int copySource(int id,uint8_t* destination,int capacity,int previousSequence){
    auto source=findSource(id);
    if(!source||!destination)return 0;
    std::shared_ptr<const std::vector<uint8_t>> pixels;
    int sequence;
    {
        std::lock_guard lock(source->mutex);
        pixels=source->pixels;
        sequence=source->sequence;
    }
    if(!pixels||sequence==previousSequence||capacity!=int(pixels->size()))return 0;
    std::copy(pixels->begin(),pixels->end(),destination);
    return sequence;
}
std::string sourceError(int id){auto source=findSource(id);if(!source)return "";std::lock_guard lock(source->mutex);return source->error;}
}
