//
//  RCTBackgroundGeolocation.h
//  RCTBackgroundGeolocation
//
//  Created by Marian Hello on 04/06/16.
//  Copyright © 2016 mauron85. All rights reserved.
//

#import <UserNotifications/UserNotifications.h>
#import <React/RCTEventEmitter.h>
#import "MAURProviderDelegate.h"

@interface RCTBackgroundGeolocation : RCTEventEmitter <MAURProviderDelegate, UNUserNotificationCenterDelegate>

@end
