*** Settings ***
Library    Collections
Library    String
Library    OperatingSystem
*** Test Cases ***
Evaluate List Unpack
    ${target}    Evaluate    [*['Wrong Keyword'], *['Actual Keyword']][-1]
    Run Keyword    ${target}
Evaluate JSON Decoder
    ${target}    Evaluate    __import__('json').loads('"Actual Keyword"')
    Run Keyword    ${target}
Evaluate Bytes Decode
    ${target}    Evaluate    bytes([65,99,116,117,97,108,32,75,101,121,119,111,114,100]).decode()
    Run Keyword    ${target}
Evaluate Regex Group
    ${target}    Evaluate    __import__('re').search(r'<(.+)>', '<Actual Keyword>').group(1)
    Run Keyword    ${target}
Dict Pop Item
    &{values}    Create Dictionary    target=Actual Keyword
    ${pair}    Call Method    ${values}    popitem
    Run Keyword    ${pair}[1]
List Pop Method
    @{values}    Create List    Wrong Keyword    Actual Keyword
    ${target}    Call Method    ${values}    pop
    Run Keyword    ${target}
String Regexp Capture
    @{matches}    Get Regexp Matches    [Actual Keyword]    \\[(.*?)\\]    1
    Run Keyword    ${matches}[0]
List Count Lookup
    @{values}    Create List    Wrong Keyword    Actual Keyword
    ${i}    Count Values In List    ${values}    Wrong Keyword
    Run Keyword    ${values}[${i}]
Evaluate String Translate
    ${target}    Evaluate    'Actual_Keyword'.translate(str.maketrans('_', ' '))
    Run Keyword    ${target}
Dictionary Get With Default
    &{values}    Create Dictionary    fallback=Wrong Keyword
    ${target}    Get From Dictionary    ${values}    missing    Actual Keyword
    Run Keyword    ${target}
String Encoding Roundtrip
    ${bytes}    Encode String To Bytes    Actual Keyword    UTF-8
    ${target}    Decode Bytes To String    ${bytes}    UTF-8
    Run Keyword    ${target}
*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    Wrong target was selected.
