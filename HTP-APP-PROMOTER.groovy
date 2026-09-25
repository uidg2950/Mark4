#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

//
String metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Metrics
def build_user = 'uidg4627'
def stash_name = 'build-properties'

// Declare variables at global level
def checkout_to
def parsing_rule="subaru"
def properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace
/* Dear integrator: Since globals are shared across nodes,
*  be sure that stored objects in local variables implement the Serializable class.
*  Ex: String, Boolean
*/
def is_daily_build = (params.BASELINE_NAME =~ '_JENKINS_')? true : false
def is_tvip_build = (params.BASELINE_NAME =~ '_rh850')? true : false
def promote_script = (is_tvip_build)? "promote_to_stable_tvip.sh": "promote_to_stable.sh"

/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/
def stream_map = [
    (metrics_node):
    [
        'Metrics Evaluation' : [ 'otp-mdm9x28-2.y' ],
        'Promote Stable' : [ 'otp-mdm9x28-2.y' ]
    ],
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BUILD_LOG_URL=" + env.BUILD_URL,
    "BUILD_NUMBER=" + env.BUILD_NUMBER,
    "JENKINS_HOME=" + env.JENKINS_HOME,
    "JOB_BASE_NAME=" + env.JOB_BASE_NAME,
    "JOB_NAME=" + env.JOB_NAME,
/* From build parameters */
    "RELEASE_ID=" + params.RELEASE_ID,
    "BASELINE_NAME=" + params.BASELINE_NAME,
    "PUSH_RESULTS=" + params.PUSH_RESULTS,
    "SEND_TO=" + params.SEND_TO,
]

/* prepare allowed stages */
metrics_stages = stream_map[metrics_node]

node(metrics_node)
{
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    parsing_rule_path = "${checkout_to}/config/parsing/subaru"
    build_status = (currentBuild.result == 'FAILURE') ? "failed" : "success"

    checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])

    try {
        /***********************************************/
        stage_name = 'Metrics Evaluation'
        /***********************************************/
        if(metrics_stages[stage_name].contains(params.RELEASE_ID) && (is_daily_build || is_tvip_build))
        {
            stage("${stage_name}")
            {
                env_list.add("WORKSPACE=" + workspace)
                withEnv(env_list)
                {
                    sh "touch ${workspace}/$properties_file"
                    sh("python3 ${checkout_to}/jenkins_trigger_promote_to_stable.py ${params.RELEASE_ID} ${params.BASELINE_NAME}")
                    /* Notification of Summary*/
                    sh("python3 ${checkout_to}/promote_report_email_generator.py ${env.WORKSPACE} ${env.BUILD_NUMBER} ${env.SEND_TO}")
                    save_environment(workspace, properties_file, stash_name)
                    env_list = update_environment(stash_name, properties_file, env_list)
                } /* withEnv */
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'Promote Stable'
        /***********************************************/
        if(metrics_stages[stage_name].contains(params.RELEASE_ID) && (is_daily_build || is_tvip_build))
        {
            stage("${stage_name}")
            {
                env_list = update_environment(stash_name, properties_file, env_list)
                withEnv(env_list)
                {
                    if("${env.PUSH_RESULTS}" == 'true')
                    {
                        sh("bash ${checkout_to}/linux/${promote_script} ${env.WORKSPACE} ${env.BASELINE_NAME}")
                        save_environment(workspace, properties_file, stash_name)
                        env_list = update_environment(stash_name, properties_file, env_list)
                     }
                     else{
                         echo "No Promotion"
                    } /* env.PUSH_RESULTS */
                } /* withEnv */
            } /* stage */
        } /* check stage */
    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
    } finally {
        withEnv(env_list)
        {
            currentBuild.description = "${env.BASELINE_NAME}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path , unstableOnWarning: false, useProjectRule: true])
        } /* withEnv */
        /* Free space from the node */
        deleteDir()
    } /* finally */
} /* node */
/* End Main Execution */


/*
 * Method definition
 */
def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key )
        {
            found = true
            if(element_value != env_value)
            {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ){
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */


def save_environment(String workspace, String properties_file, String stash_name)
{
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    if(isUnix()){
    sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    } else {
        bat("if not exist ${properties_file} copy ${workspace}\\${properties_file}")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list)
{
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list)
    {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties)
        {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ? property_value : ' '

            if (environment_key == property_key && environment_value != property_value)
            {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties)
    {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ? property_value : ' '

        for (environment in env_list)
        {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key)
            {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists)
        {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */
