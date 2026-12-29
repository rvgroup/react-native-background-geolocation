//
//  MAURPostLocationTask.m
//  BackgroundGeolocation
//
//  Created by Marian Hello on 27/04/2018.
//  Copyright © 2018 mauron85. All rights reserved.
//

#import <Foundation/Foundation.h>
#import "Reachability.h"
#import "MAURSQLiteLocationDAO.h"
#import "MAURBackgroundSync.h"
#import "MAURConfig.h"
#import "MAURLogging.h"
#import "MAURPostLocationTask.h"
#import "MAURSQLiteLocationDAO.h"

static NSString * const TAG = @"MAURPostLocationTask";

@interface MAURPostLocationTask() <MAURBackgroundSyncDelegate>
{
    
}
@end

@implementation MAURPostLocationTask
{
    Reachability *reach;
    MAURBackgroundSync *uploader;
    NSURLSession *postSession;
    dispatch_queue_t postQueue;
    BOOL hasConnectivity;
}

static MAURLocationTransform s_locationTransform = nil;

- (instancetype) init
{
    self = [super init];

    if (self == nil) {
        return self;
    }

    hasConnectivity = YES;
    postQueue = dispatch_queue_create("com.marianhello.bgloc.postQueue", DISPATCH_QUEUE_SERIAL);

    NSURLSessionConfiguration *sessionConfig = [NSURLSessionConfiguration defaultSessionConfiguration];
    sessionConfig.timeoutIntervalForRequest = 30.0;
    sessionConfig.timeoutIntervalForResource = 60.0;
    postSession = [NSURLSession sessionWithConfiguration:sessionConfig];

    uploader = [[MAURBackgroundSync alloc] init];
    uploader.delegate = self;

    // Avoid reachabilityWithHostname:@"www.google.com" which can fail on
    // restricted networks even when the app's own API is reachable, and do not
    // stop the notifier after the first reachable callback.
    reach = [Reachability reachabilityForInternetConnection];
    __weak typeof(self) weakSelf = self;
    reach.reachableBlock = ^(Reachability *_reach) {
        __strong typeof(weakSelf) strongSelf = weakSelf;
        if (strongSelf != nil) {
            strongSelf->hasConnectivity = YES;
        }
    };

    reach.unreachableBlock = ^(Reachability *_reach) {
        __strong typeof(weakSelf) strongSelf = weakSelf;
        if (strongSelf != nil) {
            strongSelf->hasConnectivity = NO;
        }
    };

    return self;
}

- (void) start
{
    hasConnectivity = YES;
    [reach startNotifier];
}

- (void) stop
{
    [reach stopNotifier];
}

- (MAURLocation * _Nullable) persistLocation:(MAURLocation * _Nonnull)inLocation
{
    MAURLocationTransform locationTransform = s_locationTransform;
    MAURLocation *location = inLocation;

    if (locationTransform != nil) {
        location = locationTransform(location);
        if (location == nil) {
            return nil;
        }
    }

    MAURSQLiteLocationDAO *locationDAO = [MAURSQLiteLocationDAO sharedInstance];
    MAURConfig *config = self.config;
    NSInteger maxLocations = config.maxLocations != nil ? config.maxLocations.integerValue : 10000;
    NSNumber *locationId = [locationDAO persistLocation:location limitRows:maxLocations];
    if (locationId != nil && [locationId longLongValue] >= 0) {
        location.locationId = locationId;
    }

    return location;
}

- (void) enqueue:(MAURLocation * _Nonnull)location
{
    MAURConfig *config = self.config;
    if (config == nil) {
        return;
    }

    dispatch_async(postQueue, ^{
        MAURSQLiteLocationDAO *locationDAO = [MAURSQLiteLocationDAO sharedInstance];
        NSNumber *locationId = location.locationId;

        if (self->hasConnectivity && [config hasValidUrl]) {
            NSError *error = nil;
            if ([self post:location toUrl:config.url withTemplate:config._template withHttpHeaders:config.httpHeaders error:&error]) {
                if (locationId != nil) {
                    [locationDAO deleteLocation:locationId error:nil];
                }
            }
        }

        if ([config hasValidSyncUrl]) {
            NSNumber *locationsCount = [locationDAO getLocationsForSyncCount];
            if (locationsCount && [locationsCount integerValue] >= config.syncThreshold.integerValue) {
                DDLogDebug(@"%@ Attempt to sync locations: %@ threshold: %@", TAG, locationsCount, config.syncThreshold);
                [self sync];
            }
        }
    });
}

- (void) add:(MAURLocation * _Nonnull)inLocation
{
    MAURLocation *persisted = [self persistLocation:inLocation];
    if (persisted != nil) {
        [self enqueue:persisted];
    }
}

- (BOOL) post:(MAURLocation*)location toUrl:(NSString*)url withTemplate:(id)locationTemplate withHttpHeaders:(NSMutableDictionary*)httpHeaders error:(NSError * __autoreleasing *)outError;
{
    NSArray *locations = [[NSArray alloc] initWithObjects:[location toResultFromTemplate:locationTemplate], nil];
    NSData *data = [NSJSONSerialization dataWithJSONObject:locations options:0 error:outError];
    if (!data) {
        return NO;
    }

    NSURL *targetUrl = [NSURL URLWithString:url];
    if (targetUrl == nil) {
        return NO;
    }

    NSMutableURLRequest *request = [NSMutableURLRequest requestWithURL:targetUrl
                                                           cachePolicy:NSURLRequestReloadIgnoringLocalCacheData
                                                       timeoutInterval:30.0];
    [request setValue:@"application/json" forHTTPHeaderField:@"Content-Type"];
    [request setHTTPMethod:@"POST"];
    if (httpHeaders != nil) {
        for (id key in httpHeaders) {
            id value = [httpHeaders objectForKey:key];
            if ([key isKindOfClass:[NSString class]] && value != nil) {
                [request setValue:[NSString stringWithFormat:@"%@", value] forHTTPHeaderField:key];
            }
        }
    }
    [request setHTTPBody:data];

    __block NSHTTPURLResponse *urlResponse = nil;
    __block NSError *requestError = nil;
    dispatch_semaphore_t sema = dispatch_semaphore_create(0);

    NSURLSessionDataTask *task = [postSession dataTaskWithRequest:request completionHandler:^(NSData * _Nullable responseData, NSURLResponse * _Nullable response, NSError * _Nullable error) {
        if ([response isKindOfClass:[NSHTTPURLResponse class]]) {
            urlResponse = (NSHTTPURLResponse *)response;
        }
        requestError = error;
        dispatch_semaphore_signal(sema);
    }];
    [task resume];

    dispatch_time_t waitTimeout = dispatch_time(DISPATCH_TIME_NOW, (int64_t)(35 * NSEC_PER_SEC));
    if (dispatch_semaphore_wait(sema, waitTimeout) != 0) {
        [task cancel];
        requestError = [NSError errorWithDomain:NSURLErrorDomain code:NSURLErrorTimedOut userInfo:nil];
    }

    if (outError != NULL && requestError != nil) {
        *outError = requestError;
    }

    NSInteger statusCode = urlResponse != nil ? urlResponse.statusCode : 0;

    if (statusCode == 285)
    {
        // Okay, but we don't need to continue sending these
        DDLogDebug(@"Location was sent to the server, and received an \"HTTP 285 Updated Not Required\"");

        dispatch_async(dispatch_get_main_queue(), ^{
            if (self->_delegate && [self->_delegate respondsToSelector:@selector(postLocationTaskRequestedAbortUpdates:)])
            {
                [self->_delegate postLocationTaskRequestedAbortUpdates:self];
            }
        });
    }

    if (statusCode == 401)
    {
        dispatch_async(dispatch_get_main_queue(), ^{
            if (self->_delegate && [self->_delegate respondsToSelector:@selector(postLocationTaskHttpAuthorizationUpdates:)])
            {
                [self->_delegate postLocationTaskHttpAuthorizationUpdates:self];
            }
        });
    }

    // All 2xx statuses are okay
    if (requestError == nil && statusCode >= 200 && statusCode < 300)
    {
        return YES;
    }

    if (requestError == nil) {
        DDLogDebug(@"%@ Server error while posting locations responseCode: %ld", TAG, (long)statusCode);
    } else {
        DDLogError(@"%@ Error while posting locations %@", TAG, [requestError localizedDescription]);
    }

    return NO;
}

- (void) sync
{
    if ([self.config hasValidSyncUrl]) {
        [uploader sync:self.config.syncUrl withTemplate:self.config._template withHttpHeaders:self.config.httpHeaders];
    }
}

#pragma mark - Location transform

+ (void) setLocationTransform:(MAURLocationTransform _Nullable)transform
{
    s_locationTransform = transform;
}

+ (MAURLocationTransform _Nullable) locationTransform
{
    return s_locationTransform;
}

#pragma mark - MAURBackgroundSyncDelegate

- (void)backgroundSyncRequestedAbortUpdates:(MAURBackgroundSync *)task
{
    if (_delegate && [_delegate respondsToSelector:@selector(postLocationTaskRequestedAbortUpdates:)])
    {
        [_delegate postLocationTaskRequestedAbortUpdates:self];
    }
}

- (void)backgroundSyncHttpAuthorizationUpdates:(MAURBackgroundSync *)task
{
    if (_delegate && [_delegate respondsToSelector:@selector(postLocationTaskHttpAuthorizationUpdates:)])
    {
        [_delegate postLocationTaskHttpAuthorizationUpdates:self];
    }
}

@end
