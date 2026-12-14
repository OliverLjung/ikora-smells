*** Settings ***
Library    ../shared/nested/tool.py    AS    Tool
*** Test Cases ***
44_library_keyword_name_inline_expression
    ${ns}    Set Variable    Tool
    Run Keyword    ${{$ns + "." + "Perform Task"}}
*** Keywords ***
tools/do_thing
    No Operation
