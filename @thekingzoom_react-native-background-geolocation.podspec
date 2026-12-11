require 'json'

package = JSON.parse(File.read(File.join(__dir__, 'package.json')))

Pod::Spec.new do |s|
  s.name         = "@thekingzoom/react-native-background-geolocation"
  s.version      = package['version']
  s.summary      = package['description']
  s.license      = package['license']

  s.authors      = package['author']
  s.homepage     = package['homepage']
  s.platform     = :ios, "15.1"

  s.source       = { :path => "ios" }
  s.source_files  = "ios/**/*.{h,m,mm}"
  s.exclude_files = "ios/common/BackgroundGeolocationTests/*.{h,m}"
  s.requires_arc  = true

  s.frameworks = 'CoreLocation', 'AudioToolbox', 'SystemConfiguration', 'UIKit', 'UserNotifications'
  s.library = 'sqlite3'
  s.dependency 'React-Core'

  s.resource_bundles = {
    'RNBackgroundGeolocationPrivacy' => ['ios/PrivacyInfo.xcprivacy']
  }

  s.pod_target_xcconfig = {
    'DEFINES_MODULE' => 'YES'
  }
end
