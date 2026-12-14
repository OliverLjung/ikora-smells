*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         common.resource

*** Keywords ***
Closure Entry 011
    [Arguments]    ${value}
    Closure Step 011 00    ${value}
    Closure Step 011 01    ${value}
    Closure Step 011 02    ${value}
    Closure Step 011 03    ${value}
    Closure Step 011 04    ${value}
    Closure Step 011 05    ${value}
    Closure Step 011 06    ${value}
    Closure Step 011 07    ${value}
    Closure Step 011 08    ${value}
    Closure Step 011 09    ${value}

Closure Step 011 00
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 011 01
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 011 02
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 011 03
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 011 04
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 011 05
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 011 06
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 011 07
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 011 08
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 011 09
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

