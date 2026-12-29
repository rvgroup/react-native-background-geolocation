//
//  MAURBackgroundSync.m
//
//  Created by Marian Hello on 07/07/16.
//  Copyright © 2016 mauron85. All rights reserved.
//

#import "UIKit/UIKit.h"
#import "MAURLogging.h"
#import "MAURBackgroundSync.h"
#import "MAURSQLiteLocationDAO.h"

@interface MAURBackgroundSync ()  <NSURLSessionDelegate, NSURLSessionTaskDelegate>
{
    NSURLSession *urlSession;
    NSMutableArray *tasks;
    NSMutableDictionary<NSNumber *, NSArray<NSNumber *> *> *taskLocationIds;
    NSMutableSet<NSNumber *> *inFlightLocationIds;
}
@end

@implementation MAURBackgroundSync

- (instancetype) init
{
    if(!(self = [super init])) return nil;

    tasks = [[NSMutableArray alloc] init];
    taskLocationIds = [[NSMutableDictionary alloc] init];
    inFlightLocationIds = [[NSMutableSet alloc] init];

    NSURLSessionConfiguration *conf = [NSURLSessionConfiguration backgroundSessionConfigurationWithIdentifier:@"com.marianhello.session"];
    conf.allowsCellularAccess = YES;
    urlSession = [NSURLSession sessionWithConfiguration:conf delegate:self delegateQueue:[NSOperationQueue mainQueue]];
    
    return self;
}

- (void)start
{
    __block UIBackgroundTaskIdentifier bgTask = [[UIApplication sharedApplication] beginBackgroundTaskWithExpirationHandler:^{
        [[UIApplication sharedApplication] endBackgroundTask:bgTask];
    }];    
    
    [urlSession getTasksWithCompletionHandler:^(NSArray *dataTasks, NSArray *uploadTasks, NSArray *downloadTasks) {
        for(NSURLSessionUploadTask *task in uploadTasks) {
            DDLogInfo(@"Restored upload task %zu for %@", (unsigned long)task.taskIdentifier, task.originalRequest.URL);
            [self->tasks addObject:task];
            [task resume];
        }
        
        [[UIApplication sharedApplication] endBackgroundTask:bgTask];
    }];
}

- (void)cancel
{
    for(NSURLSessionTask *task in [tasks copy]) {
        [task cancel];
    }
}

- (void) sync:(NSString * _Nonnull)url withTemplate:(id)locationTemplate withHttpHeaders:(NSMutableDictionary * _Nullable)httpHeaders
{
    MAURSQLiteLocationDAO* locationDAO = [MAURSQLiteLocationDAO sharedInstance];
    NSArray<MAURLocation *> *pending = [locationDAO peekLocationsForSync];

    NSMutableArray<MAURLocation *> *locations = [[NSMutableArray alloc] init];
    NSMutableArray<NSNumber *> *batchIds = [[NSMutableArray alloc] init];
    @synchronized (inFlightLocationIds) {
        for (MAURLocation *location in pending) {
            if (location.locationId != nil && ![inFlightLocationIds containsObject:location.locationId]) {
                [locations addObject:location];
                [batchIds addObject:location.locationId];
                [inFlightLocationIds addObject:location.locationId];
            }
        }
    }

    if (locations.count == 0) {
        DDLogDebug(@"Nothing to sync");
        return;
    }

    NSMutableArray *jsonArray = [[NSMutableArray alloc] initWithCapacity:[locations count]];
    for (MAURLocation *location in locations) {
        [jsonArray addObject:[location toResultFromTemplate:locationTemplate]];
    }

    NSError *error = nil;
    NSData *jsonData = [NSJSONSerialization dataWithJSONObject:jsonArray options:0 error:&error];
    if (jsonData == nil) {
        @synchronized (inFlightLocationIds) {
            for (NSNumber *locId in batchIds) {
                [inFlightLocationIds removeObject:locId];
            }
        }
        DDLogError(@"Failed to serialize locations for sync: %@", error);
        return;
    }

    NSString *fileName = [NSString stringWithFormat:@"locations_%@.json", [[NSUUID UUID] UUIDString]];
    NSURL *jsonUrl = [NSURL fileURLWithPath:[NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES)[0] stringByAppendingPathComponent:fileName]];
    if (![jsonData writeToFile:jsonUrl.path atomically:YES]) {
        @synchronized (inFlightLocationIds) {
            for (NSNumber *locId in batchIds) {
                [inFlightLocationIds removeObject:locId];
            }
        }
        DDLogError(@"Failed to write sync batch file: %@", jsonUrl.path);
        return;
    }
    uint64_t bytesTotalForThisFile = [[[NSFileManager defaultManager] attributesOfItemAtPath:jsonUrl.path error:nil] fileSize];

    NSURL *targetUrl = [NSURL URLWithString:url];
    if (targetUrl == nil) {
        [[NSFileManager defaultManager] removeItemAtURL:jsonUrl error:NULL];
        @synchronized (inFlightLocationIds) {
            for (NSNumber *locId in batchIds) {
                [inFlightLocationIds removeObject:locId];
            }
        }
        return;
    }

    NSMutableURLRequest *request = [[NSMutableURLRequest alloc] initWithURL:targetUrl];
    [request setHTTPMethod:@"POST"];
    [request setValue:[NSString stringWithFormat:@"%llu", bytesTotalForThisFile] forHTTPHeaderField:@"Content-Length"];
    [request setValue:@"application/json" forHTTPHeaderField:@"Content-Type"];

    if (httpHeaders != nil) {
        for(id key in httpHeaders) {
            id value = [httpHeaders objectForKey:key];
            if ([key isKindOfClass:[NSString class]] && value != nil) {
                [request setValue:[NSString stringWithFormat:@"%@", value] forHTTPHeaderField:key];
            }
        }
    }
    NSURLSessionTask *task = [urlSession uploadTaskWithRequest:request fromFile:jsonUrl];
    task.taskDescription = fileName;
    @synchronized (inFlightLocationIds) {
        taskLocationIds[@(task.taskIdentifier)] = batchIds;
    }
    [tasks addObject:task];
    DDLogInfo(@"Started upload for %@ as task %zu/%@/%@", jsonUrl.lastPathComponent, (unsigned long)task.taskIdentifier, task.taskDescription, task);
    [task resume];
}

// http://stackoverflow.com/a/572623/48125
NSString *stringFromFileSize(unsigned long long theSize)
{
    double floatSize = theSize;
    if (theSize<1023)
        return([NSString stringWithFormat:@"%lli bytes",theSize]);
    floatSize = floatSize / 1024;
    if (floatSize<1023)
        return([NSString stringWithFormat:@"%1.1f KB",floatSize]);
    floatSize = floatSize / 1024;
    if (floatSize<1023)
        return([NSString stringWithFormat:@"%1.1f MB",floatSize]);
    floatSize = floatSize / 1024;
    
    return([NSString stringWithFormat:@"%1.1f GB",floatSize]);
}

- (NSString*)status
{
    int64_t sent = 0, toSend = 0;
    for(NSURLSessionUploadTask *task in tasks) {
        sent += task.countOfBytesSent;
        toSend += task.countOfBytesExpectedToSend;
    }
    return [NSString stringWithFormat:@"%@ being uploaded (%@ of %@)\nFiles on disk: %@",
        [tasks valueForKeyPath:@"taskDescription"],
        stringFromFileSize(sent),
        stringFromFileSize(toSend),

        [[NSFileManager defaultManager]
         contentsOfDirectoryAtPath:NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES)[0]
         error:NULL]
    ];
}


#pragma mark -
- (void)URLSession:(NSURLSession *)session task:(NSURLSessionTask *)task didCompleteWithError:(nullable NSError *)error
{
    NSInteger statusCode = [task.response isKindOfClass:[NSHTTPURLResponse class]]
            ? [(NSHTTPURLResponse *)task.response statusCode]
            : 0;
    BOOL succeeded = (error == nil && statusCode >= 200 && statusCode < 300);

    DDLogInfo(@"Finished uploading task %zu %@: %@ %@, HTTP %ld", (unsigned long)[task taskIdentifier], task.originalRequest.URL, error ?: @"Success", task.response, (long)statusCode);

    [tasks removeObject:task];

    NSArray<NSNumber *> *batchIds = nil;
    @synchronized (inFlightLocationIds) {
        batchIds = taskLocationIds[@(task.taskIdentifier)];
        [taskLocationIds removeObjectForKey:@(task.taskIdentifier)];
        for (NSNumber *locId in batchIds) {
            [inFlightLocationIds removeObject:locId];
        }
    }
    if (succeeded && batchIds.count > 0) {
        [[MAURSQLiteLocationDAO sharedInstance] deleteLocationsByIds:batchIds];
    }

    if (task.taskDescription != nil) {
        NSURL *fullPath = [NSURL fileURLWithPath:[NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES)[0] stringByAppendingPathComponent:task.taskDescription]];
        [[NSFileManager defaultManager] removeItemAtURL:fullPath error:NULL];
    }
    
    if (statusCode == 285)
    {
        // Okay, but we don't need to continue sending these
        DDLogDebug(@"Locations were uploaded to the server, and received an \"HTTP 285 Updates Not Required\"");
        
        dispatch_async(dispatch_get_main_queue(), ^{
            if (_delegate && [_delegate respondsToSelector:@selector(backgroundSyncRequestedAbortUpdates:)])
            {
                [_delegate backgroundSyncRequestedAbortUpdates:self];
            }
        });
    }

    if (statusCode == 401)
    {   
        dispatch_async(dispatch_get_main_queue(), ^{
            if (_delegate && [_delegate respondsToSelector:@selector(backgroundSyncHttpAuthorizationUpdates:)])
            {
                [_delegate backgroundSyncHttpAuthorizationUpdates:self];
            }
        });
    }
}

- (void)URLSession:(NSURLSession *)session dataTask:(NSURLSessionDataTask *)dataTask didReceiveData:(NSData *)data
{
    DDLogInfo(@"Response:: %@", [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding]);
}

- (void)URLSession:(NSURLSession *)session didBecomeInvalidWithError:(nullable NSError *)error
{
    DDLogError(@"Autosync failed :( %@", error);
}

- (void)URLSessionDidFinishEventsForBackgroundURLSession:(NSURLSession *)session
{
    DDLogInfo(@"finished events for bg session");
}

@end
