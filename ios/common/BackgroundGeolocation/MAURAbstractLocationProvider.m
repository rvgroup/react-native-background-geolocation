//
//  MAURAbstractLocationProvider.m
//  BackgroundGeolocation
//
//  Created by Marian Hello on 14/09/2016.
//  Copyright © 2016 mauron85. All rights reserved.
//

#import "MAURAbstractLocationProvider.h"
#import <UserNotifications/UserNotifications.h>

@implementation MAURAbstractLocationProvider

@synthesize delegate;

- (instancetype) init
{
    if( [self class] == [MAURAbstractLocationProvider class])
    {
        NSAssert(false, @"You cannot init this class directly. Instead, use a subclass e.g. DistanceFilterLocationProvider.h");
        return nil;
    }
    
    self = [super init];
    if (self == nil) {
        return self;
    }
    
    return self;
}

- (void) notify:(NSString*)message
{
    if (@available(iOS 10.0, *)) {
        UNMutableNotificationContent *content = [[UNMutableNotificationContent alloc] init];
        content.body = message;
        content.sound = nil;

        UNNotificationRequest *request = [UNNotificationRequest requestWithIdentifier:[[NSUUID UUID] UUIDString]
                                                                              content:content
                                                                              trigger:nil];
        [[UNUserNotificationCenter currentNotificationCenter] addNotificationRequest:request
                                                               withCompletionHandler:nil];
    }
}

- (void) onTerminate
{
    // override in sub class
}

- (void) onSwitchMode:(MAUROperationalMode)mode
{
    // override in sub class
}

@end
