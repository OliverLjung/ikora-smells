*** Settings ***
Library    String
Library    Collections
Library    OperatingSystem

*** Test Cases ***
Regexp Groups As Target
    @{groups}=    Get Regexp Matches    prefix-Go Action-suffix    prefix-(.*)-suffix    1
    Run Keyword    ${groups}[0]

Fetch Environment With Default
    ${target}=    Get Environment Variable    IKORA_FIXTURE_ABSENT_984731    Go Action
    Run Keyword    ${target}

Collection Remove From List
    @{names}=    Create List    Go Action
    ${target}=    Remove From List    ${names}    0
    Run Keyword    ${target}

String Case Conversion
    ${target}=    Convert To Title Case    go action
    Run Keyword    ${target}

Evaluate Conditional Lambda
    ${target}=    Evaluate    (lambda x: x if x else 'No Operation')('Go Action')
    Run Keyword    ${target}

*** Keywords ***
Go Action
    No Operation


